package com.af9.core.datacenter;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.TickTask;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Coolant Distribution Unit (gtceu:coolant_distribution_unit): a 2 x 2 x 1 multiblock that sits against a row of
 * server racks. It holds the <b>Cooling Fluid</b> that pipes bring from the Evaporation Tower and hands it out to every rack of the
 * row (racks that touch each other count as one row), and takes the <b>Hot Cooling Fluid</b> back from them for the pipe to the tower.
 * It needs power from an energy hatch ({@link #EUT} EU/t) for its pumps; no power, no pumping. Like GregTech's Data Bank it runs
 * no recipe: its recipe logic only shows whether it is pumping.
 * <p>
 * Its two tanks are on the controller block: the pipes connect to it directly. Spec: docs/datacenter.md. Not tested in game yet.
 */
public class CoolantDistributionUnitMachine extends WorkableElectricMultiblockMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            CoolantDistributionUnitMachine.class, WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Power the pumps take (MV: 128 EU/t is one amp of MV). */
    public static final long EUT = 120;
    public static final int TANK_CAPACITY = 64_000;
    /** Most one pass of the pumps (a second) moves in one direction, mB. */
    public static final int PUMP_RATE = 8_000;
    /** A rack is topped up once it holds less than this share of its tank. */
    private static final float REFILL_BELOW = 0.9F;

    @Persisted
    public final NotifiableFluidTank coolantTank;
    @Persisted
    public final NotifiableFluidTank hotTank;

    @DescSynced
    private int coolantMb, hotMb, racks;

    private TickableSubscription pumpSub;

    public CoolantDistributionUnitMachine(IMachineBlockEntity holder) {
        super(holder);
        this.coolantTank = new NotifiableFluidTank(this, 1, TANK_CAPACITY, IO.IN).setFilter(Datacenter::isCoolingFluid);
        this.hotTank = new NotifiableFluidTank(this, 1, TANK_CAPACITY, IO.OUT).setFilter(Datacenter::isHotCoolingFluid);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    public int coolantMb() {
        return coolantMb;
    }

    public int hotMb() {
        return hotMb;
    }

    public int racks() {
        return racks;
    }

    // ---- life cycle ------------------------------------------------------------------------------------------

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        schedule();
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        stop();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (isFormed()) schedule();
    }

    @Override
    public void onUnload() {
        super.onUnload();
        stop();
    }

    private void schedule() {
        if (getLevel() instanceof ServerLevel server) {
            server.getServer().tell(new TickTask(0, () -> {
                if (isFormed()) pumpSub = subscribeServerTick(pumpSub, this::pump);
            }));
        }
    }

    private void stop() {
        if (pumpSub != null) {
            pumpSub.unsubscribe();
            pumpSub = null;
        }
    }

    // ---- pumping ---------------------------------------------------------------------------------------------

    private void pump() {
        if (!isFormed()) return;
        RecipeLogic logic = getRecipeLogic();
        boolean powered = energyContainer != null && energyContainer.getEnergyStored() >= EUT && isWorkingEnabled();
        if (powered && energyContainer.removeEnergy(EUT) == EUT) {
            if (!logic.isWaiting() && logic.getStatus() != RecipeLogic.Status.WORKING) {
                logic.setStatus(RecipeLogic.Status.WORKING);
            }
        } else if (logic.getStatus() == RecipeLogic.Status.WORKING) {
            logic.setStatus(RecipeLogic.Status.IDLE);
            powered = false;
        } else {
            powered = false;
        }
        if (getOffsetTimer() % 20 != 0) return;
        if (powered) distribute();
        coolantMb = coolantTank.getFluidInTank(0).getAmount();
        hotMb = hotTank.getFluidInTank(0).getAmount();
        markDirty();
    }

    /** One second of pumping: hot fluid back from the racks, cooling fluid out to them. */
    private void distribute() {
        Set<BlockPos> own = new HashSet<>(getMultiblockState().getCache());
        own.add(getPos());
        List<ServerRackMachine> row = ServerRackMachine.networkFrom(getLevel(), own, own);
        racks = row.size();
        // back: hot cooling fluid
        int back = PUMP_RATE;
        for (ServerRackMachine rack : row) {
            if (back <= 0) break;
            int room = hotTank.getTankCapacity(0) - hotTank.getFluidInTank(0).getAmount();
            int amount = Math.min(Math.min(back, room), rack.hot.getFluidInTank(0).getAmount());
            if (amount <= 0) continue;
            FluidStack taken = rack.hot.drainInternal(amount, IFluidHandler.FluidAction.EXECUTE);
            hotTank.fillInternal(taken, IFluidHandler.FluidAction.EXECUTE);
            back -= taken.getAmount();
        }
        // out: cooling fluid, to the racks that are running low
        int out = PUMP_RATE;
        for (ServerRackMachine rack : row) {
            if (out <= 0) break;
            int have = rack.coolant.getFluidInTank(0).getAmount();
            if (have >= ServerRackMachine.COOLANT_CAPACITY * REFILL_BELOW) continue;
            int want = Math.min(out, ServerRackMachine.COOLANT_CAPACITY - have);
            FluidStack offer = coolantTank.drainInternal(want, IFluidHandler.FluidAction.SIMULATE);
            if (offer.isEmpty()) break;
            int filled = rack.coolant.fillInternal(offer, IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0) {
                coolantTank.drainInternal(filled, IFluidHandler.FluidAction.EXECUTE);
                out -= filled;
            }
        }
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        super.addDisplayText(textList);
        if (!isFormed()) return;
        textList.add(Component.translatable("af9.datacenter.cdu.status", isActive() ?
                Component.translatable("af9.datacenter.cdu.pumping").withStyle(ChatFormatting.GREEN) :
                Component.translatable("af9.datacenter.cdu.idle").withStyle(ChatFormatting.GRAY)));
        textList.add(Component.translatable("af9.datacenter.cdu.racks", racks));
        textList.add(Component.translatable("af9.datacenter.cdu.cooling", coolantMb, TANK_CAPACITY)
                .withStyle(ChatFormatting.AQUA));
        textList.add(Component.translatable("af9.datacenter.cdu.hot", hotMb, TANK_CAPACITY)
                .withStyle(ChatFormatting.GOLD));
    }
}
