package com.af9.core.machine.part;

import com.af9.core.machine.LithoMachine;
import com.af9.core.thermal.IHeatEmitter;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.widget.TankWidget;
import com.gregtechceu.gtceu.api.machine.feature.IAuxiliaryFluidPart;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;

import com.lowdragmc.lowdraglib.gui.widget.ImageWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import org.jetbrains.annotations.Nullable;

/**
 * Air Conditioning Hatch (MV-IV): the cooling of the Photolithography Line and Scanner. The machines are built as clean
 * rooms, so they cool with air: a print puts {@link com.af9.core.litho.LithoMode#heatLoad()} cooling units of heat into
 * the chamber and the hatches in the structure have to remove it. It draws a quarter of an amp of its tier while a
 * print runs ({@link #drawFor}), and every cooling unit it removes leaves the room again as warm air from its front
 * ({@link IHeatEmitter}: the hook for the Temperature Update).
 *
 * <p><b>The cooling loop.</b> The hatch holds a {@link Refrigerant} in a tank (500 mB x 2^tier: MV 2,000 to IV 16,000) that
 * nothing fills directly: the machine tops it up from the <b>fluid input hatches in Auxiliary mode</b> (screwdriver) of its
 * structure ({@link #refillFrom}), and while a print is being cooled the hatch uses the refrigerant up,
 * {@link #CONSUMPTION_PER_UNIT_SECOND} mB per cooling unit and second. A hatch is worth {@link #unitsFor} units (1 at MV,
 * doubling per tier) times its refrigerant's {@link Refrigerant#factor} (ammonia 1, isobutane 1.25, R-22 1.5, R-134a
 * 2), rounded; with an empty tank it is worth none, and a print whose hatch runs dry mid-run counts as a lapse of the
 * cooling, like a lapse of its power. The tank is no recipe input: only the loop reads it.
 */
public class AirConditioningHatchPartMachine extends FluidHatchPartMachine implements IHeatEmitter {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            AirConditioningHatchPartMachine.class, FluidHatchPartMachine.MANAGED_FIELD_HOLDER);

    /** Registered by the hatch definitions (KubeJS), taken by the lithography machines' patterns. */
    public static final PartAbility AIR_CONDITIONING = new PartAbility("af9_air_conditioning");
    /** Heat units per tick the exhaust gives off per cooling unit in use: the compressor's own waste on top. */
    public static final double EXHAUST_FACTOR = 2.0;
    /** Refrigerant a hatch uses per cooling unit it carries, per second of cooling. */
    public static final int CONSUMPTION_PER_UNIT_SECOND = 2;
    /** Tank size at tier 0, in mB; the hatch has it times 2^tier (MV 2,000 ... IV 16,000). */
    public static final int INITIAL_TANK_CAPACITY = 500;

    /** The refrigerants a hatch takes and how much better than plain air conditioning each cools. */
    public enum Refrigerant {
        AMMONIA("gtceu:ammonia", 1.0),
        ISOBUTANE("gtceu:isobutane", 1.25),
        R22("gtceu:chlorodifluoromethane", 1.5),
        R134A("gtceu:tetrafluoroethane", 2.0);

        public final String fluidId;
        public final double factor;

        Refrigerant(String fluidId, double factor) {
            this.fluidId = fluidId;
            this.factor = factor;
        }

        @Nullable
        public static Refrigerant of(FluidStack stack) {
            if (stack.isEmpty()) return null;
            var key = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
            if (key == null) return null;
            for (Refrigerant r : values()) {
                if (r.fluidId.equals(key.toString())) return r;
            }
            return null;
        }
    }

    public AirConditioningHatchPartMachine(IMachineBlockEntity holder, int tier) {
        super(holder, tier, IO.IN, INITIAL_TANK_CAPACITY, 1);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    /** The tank: refrigerants only, no recipe reads it and nothing outside fills it (handler and capability IO none). */
    @Override
    protected NotifiableFluidTank createTank(int initialCapacity, int slots, Object... args) {
        return new NotifiableFluidTank(this, 1, getTankCapacity(initialCapacity, getTier()), IO.NONE, IO.NONE)
                .setFilter(stack -> Refrigerant.of(stack) != null);
    }

    /** The hatch is the consumer of the loop, never a source: it has no Auxiliary mode. */
    @Override
    protected boolean supportsAuxiliary() {
        return false;
    }

    /** No pulling from tanks next to it: the machine feeds it. */
    @Override
    protected void updateTankSubscription() {}

    @Override
    protected void updateTankSubscription(Direction newFacing) {}

    /**
     * Takes refrigerant from an Auxiliary fluid input hatch until this tank is full (or the source holds no refrigerant
     * of the kind already inside). Returns the mB moved.
     */
    public int refillFrom(IAuxiliaryFluidPart source) {
        if (!source.isAuxiliaryFluidInput()) return 0;
        int moved = 0;
        for (var storage : source.getAuxiliaryTank().getStorages()) {
            FluidStack offer = storage.getFluid();
            if (offer.isEmpty() || Refrigerant.of(offer) == null) continue;
            FluidStack mine = tank.getFluidInTank(0);
            if (!mine.isEmpty() && !mine.isFluidEqual(offer)) continue;
            int space = tank.getTankCapacity(0) - (mine.isEmpty() ? 0 : mine.getAmount());
            int amount = Math.min(space, offer.getAmount());
            if (amount <= 0) continue;
            FluidStack take = storage.drain(amount, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            if (take.isEmpty()) continue;
            moved += tank.fillInternal(take, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        }
        return moved;
    }

    /** The screen shows the tank and the units it is worth: nothing can be put in by hand. */
    @Override
    public Widget createUIWidget() {
        var group = new WidgetGroup(0, 0, 89, 63);
        group.addWidget(new ImageWidget(4, 4, 81, 55, GuiTextures.DISPLAY));
        group.addWidget(new TankWidget(tank.getStorages()[0], 67, 22, 18, 18, false, false)
                .setShowAmount(true).setDrawHoverTips(true).setBackground(GuiTextures.FLUID_SLOT));
        group.addWidget(new LabelWidget(8, 8, () -> getRefrigerantAmount() + " mB"));
        group.addWidget(new LabelWidget(8, 18, () -> {
            Refrigerant r = getRefrigerant();
            return r == null ? net.minecraft.network.chat.Component.translatable("af9.air_conditioning_hatch.empty").getString() :
                    r.name() + " x" + r.factor;
        }));
        group.addWidget(new LabelWidget(8, 28, () -> getCoolingUnits() + " CU"));
        group.addWidget(new LabelWidget(8, 38, () -> net.minecraft.network.chat.Component
                .translatable("af9.air_conditioning_hatch.feed").getString()));
        group.setBackground(GuiTextures.BACKGROUND_INVERSE);
        return group;
    }

    /** No circuit slot: nothing here is a recipe input. */
    @Override
    protected NotifiableItemStackHandler createCircuitItemHandler(Object... args) {
        return new NotifiableItemStackHandler(this, 0, IO.NONE);
    }

    @Override
    public boolean isCircuitSlotEnabled() {
        return false;
    }

    /** A screwdriver's shift-click would turn a fluid hatch into an export hatch: not this one. */
    @Override
    public boolean swapIO() {
        return false;
    }

    /** Cooling units a hatch of this tier is worth before its refrigerant: MV 1, HV 2, EV 4, IV 8. */
    public static int unitsFor(int tier) {
        return 1 << Math.max(0, tier - GTValues.MV);
    }

    /** Cooling units of a hatch of this tier charged with this refrigerant: the base units times its factor, rounded. */
    public static int unitsFor(int tier, Refrigerant refrigerant) {
        return Math.max(1, (int) Math.floor(unitsFor(tier) * refrigerant.factor + 0.5));
    }

    /** EU/t a hatch of this tier draws while it cools: a quarter of one amp of its tier. */
    public static long drawFor(int tier) {
        return GTValues.VA[tier] / 4;
    }

    /** The refrigerant in the tank, or null when it is empty. */
    @Nullable
    public Refrigerant getRefrigerant() {
        return Refrigerant.of(tank.getFluidInTank(0));
    }

    public int getRefrigerantAmount() {
        FluidStack stack = tank.getFluidInTank(0);
        return stack.isEmpty() ? 0 : stack.getAmount();
    }

    /** Cooling units the hatch gives now: none while its tank is empty. */
    public int getCoolingUnits() {
        Refrigerant refrigerant = getRefrigerant();
        return refrigerant == null ? 0 : unitsFor(getTier(), refrigerant);
    }

    public long getDraw() {
        return drawFor(getTier());
    }

    /** What the hatch uses in {@code ticks} ticks of cooling, in mB: {@link #CONSUMPTION_PER_UNIT_SECOND} per unit and second. */
    public int consumptionFor(int ticks) {
        return getCoolingUnits() * CONSUMPTION_PER_UNIT_SECOND * ticks / 20;
    }

    /**
     * Uses up the refrigerant of {@code ticks} ticks of cooling. False when the tank cannot cover it (it is emptied
     * then): the cooling lapsed. A hatch with nothing in it has nothing to carry and counts as dry.
     */
    public boolean drainRefrigerant(int ticks) {
        int amount = consumptionFor(ticks);
        if (amount <= 0) return false;
        // drainInternal: the tank has no capability at all
        FluidStack taken = tank.drainInternal(amount, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        return !taken.isEmpty() && taken.getAmount() >= amount;
    }

    //////////////////////////////////////
    // *********** Exhaust ************//
    //////////////////////////////////////

    /** Whether a machine this hatch serves is cooling right now. */
    public boolean isCooling() {
        for (IMultiController controller : getControllers()) {
            if (controller instanceof LithoMachine litho && litho.isCooling()) return true;
        }
        return false;
    }

    @Override
    public int getHeatOutput() {
        return isCooling() ? (int) Math.round(getCoolingUnits() * EXHAUST_FACTOR) : 0;
    }

    @Override
    public BlockPos getHeatPos() {
        return getPos();
    }

    @Override
    public Direction getHeatDirection() {
        return getFrontFacing();
    }

    @Override
    public Level getHeatLevel() {
        return getLevel();
    }
}
