package com.ashfall.core.datacenter;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.RotorHolderPartMachine;
import com.ashfall.core.machine.AshfallMultiblock;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Evaporation Tower (gtceu:evaporation_tower): turns Hot Cooling Fluid and water back into Cooling Fluid (recipe type
 * {@code evaporation_cooling}). A cooling tower of GregTech casings (5 x 5, 9 to 12 high, see {@code DatacenterMachines}). The heat
 * goes out of the top as steam: a <b>rotor holder</b> in the middle of the roof
 * spins its rotor while the tower works and exhausts the water that evaporated, drawn as the
 * <b>evaporation effect</b> ({@link EvaporationEffect}, a plume of white steam; the counterpart of the muffler hatch's smoke,
 * client side). The tower does not run without a rotor in that holder, and the 3 x 3 above it must stay free.
 * <p>
 * Spec: docs/datacenter.md. Not tested in game yet.
 */
public class EvaporationTowerMachine extends AshfallMultiblock {

    public static final String RECIPE_TYPE = "evaporation_cooling";
    /** A rotor holder's speed goes up by this much a tick while the tower works. */
    public static final int SPIN_UP = 3;

    /** The tower's own power, kept up whether it works or not: 1 A of LV, every tick, from an energy hatch in Auxiliary mode. */
    public static final long AUX_EUT = GTValues.V[GTValues.LV];

    private final List<RotorHolderPartMachine> holders = new ArrayList<>();
    private TickableSubscription idleSubs;

    public EvaporationTowerMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        holders.clear();
        for (MultiblockPartMachine part : getParts()) {
            if (part instanceof RotorHolderPartMachine holder) {
                holders.add(holder);
                // the rotor turns in the open air above the roof, whatever way the holder was placed
                if (part.self().getFrontFacing() != Direction.UP) part.self().setFrontFacing(Direction.UP);
            }
        }
        idleSubs = subscribeServerTick(idleSubs, this::tickIdle);
    }

    /** The tower's own power: 1 A of LV from the Auxiliary hatch, always. Without it the tower cannot start a recipe. */
    @Override
    protected long getBaseAuxiliaryEUt() {
        return isFormed() ? AUX_EUT : 0;
    }

    /** True while the Auxiliary hatches can pay the tower's power. */
    public boolean isAuxPowered() {
        return isFormed() && getAuxiliaryStored() >= AUX_EUT;
    }

    /**
     * Idle or not, the tower keeps itself up: it draws its power every tick and keeps the rotor turning, ready to process.
     * (A running recipe pays the same power through {@link #onWorking()}.)
     */
    private void tickIdle() {
        if (!isFormed()) return;
        var logic = getRecipeLogic();
        if (!logic.isWorkingEnabled()) return;
        if (!logic.isWorking() && !drawAuxiliary(AUX_EUT)) return;
        RotorHolderPartMachine holder = rotor();
        if (holder != null && holder.getRotorSpeed() < holder.getMaxRotorHolderSpeed()) {
            holder.setRotorSpeed(Math.min(holder.getMaxRotorHolderSpeed(), holder.getRotorSpeed() + SPIN_UP));
        }
    }

    @Override
    protected void onStructureInvalid() {
        holders.clear();
        if (idleSubs != null) {
            idleSubs.unsubscribe();
            idleSubs = null;
        }
        super.onStructureInvalid();
    }

    /** The rotor that exhausts the steam, if the tower has one that can turn. */
    private @Nullable RotorHolderPartMachine rotor() {
        for (RotorHolderPartMachine holder : holders) {
            if (holder.hasRotor() && holder.getRotorEfficiency() >= 0 && holder.isFrontFaceFree()) return holder;
        }
        return null;
    }

    /** No rotor, no evaporation: the steam has to go somewhere. */
    @Override
    public boolean beforeWorking(@Nullable GTRecipe recipe) {
        return rotor() != null && super.beforeWorking(recipe);
    }

    @Override
    public boolean onWorking() {
        RotorHolderPartMachine holder = rotor();
        if (holder == null) return false;
        holder.onWorking(this);
        int max = holder.getMaxRotorHolderSpeed();
        if (holder.getRotorSpeed() < max) holder.setRotorSpeed(Math.min(max, holder.getRotorSpeed() + SPIN_UP - 1));
        return super.onWorking();
    }

    /** The block above the rotor holder in the middle of the roof (the tower's height varies, so it follows the holder). */
    public @Nullable BlockPos exhaustPos() {
        for (RotorHolderPartMachine holder : holders) return holder.self().getBlockPos().above();
        return null;
    }

    /** Client: the plume of steam over the roof while the tower works. */
    @Override
    public void clientTick() {
        super.clientTick();
        BlockPos exhaust = exhaustPos();
        if (isFormed() && isActive() && getLevel() != null && exhaust != null) {
            EvaporationEffect.emit(getLevel(), exhaust, getLevel().getRandom());
        }
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        super.addDisplayText(textList);
        if (!isFormed()) return;
        if (!isAuxPowered()) {
            textList.add(Component.translatable("ashfall.datacenter.tower.no_aux").withStyle(ChatFormatting.RED));
        }
        RotorHolderPartMachine holder = holders.isEmpty() ? null : holders.get(0);
        if (holder == null) {
            textList.add(Component.translatable("ashfall.datacenter.tower.no_holder").withStyle(ChatFormatting.RED));
        } else if (!holder.hasRotor()) {
            textList.add(Component.translatable("ashfall.datacenter.tower.no_rotor").withStyle(ChatFormatting.RED));
        } else if (!holder.isFrontFaceFree()) {
            textList.add(Component.translatable("ashfall.datacenter.tower.blocked").withStyle(ChatFormatting.RED));
        } else {
            textList.add(Component.translatable("ashfall.datacenter.tower.rotor", holder.getRotorSpeed(),
                    holder.getMaxRotorHolderSpeed()).withStyle(ChatFormatting.GRAY));
        }
    }
}
