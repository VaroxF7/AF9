package com.ashfall.core.machine;

import com.ashfall.core.common.Contents;
import com.ashfall.core.machine.console.SidePanelsPage;
import com.ashfall.core.startup.AshfallMachines;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.common.AshfallSounds;
import com.ashfall.core.machine.console.AcceleratorConsoleWidget;
import com.ashfall.core.machine.console.ConsoleWidget;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.utils.GTUtil;

import com.ashfall.core.ui.Widget;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import org.jetbrains.annotations.Nullable;

/**
 * Particle Accelerator (structure and recipes in KubeJS): a storage ring built like GTNH's Compact Fusion Computer, 47
 * blocks across and 7 high, an empty beam tube inside a clean-steel shell (the superconducting bending magnets) with
 * four glass gates. Its magnets are cooled from coolant hatches only (supercooled fluids). Modes: neutron irradiation
 * (a spallation neutron beam turns neutronium wafers into optically reflective wafers), heavy-ion collision
 * (quark-gluon plasma in magnetic traps) and quark synthesis (strange matter, chromodynium).
 * <ul>
 * <li>While it runs, its beam, a light ring in the mode's colour, runs round the empty tube: the shell hides it, it
 * shows through the gates' glass, sparks spitting off the inner wall
 * ({@link com.ashfall.core.client.render.LightRingRender}, placed by particle_accelerator.js with {@link #RING_BACK}
 * ...).</li>
 * <li>Its own screen, the orbital station's layout: {@link AcceleratorConsoleWidget} in a
 * {@link SidePanelsPage}.</li>
 * <li>The beam energy grows with the voltage tier: 1 GeV at ZPM, doubling per tier.</li>
 * <li>Magnetic field, as the fusion reactors have it (fork patch 0015): the energy hatches build it, a run starts at
 * the recipe's {@code min_field} and drains its {@code decay_rate}; the capacity follows the hatches' tier.</li>
 * <li>The empty beam tube has to be filled with Xenoxid gas, which cools it: the machine pulls it from one fluid
 * input hatch into the ring ({@link #RING_FILL_CAPACITY}), a run only starts with the ring full and loses
 * {@link #LEAK_PER_RUN} of it.</li>
 * </ul>
 */
public class ParticleAcceleratorMachine extends ProcessMachine implements ILightRingMachine {

    private static final int[] COLORS = { 0xFF4ADE80, 0xFFF59E0B, 0xFFF472B6 };
    /** The accelerator's recipe types, in mode order (gtceu namespace). */
    public static final String[] RECIPE_TYPES = { "neutron_irradiation", "ion_collision", "quark_synthesis" };
    /** Their lang keys ("recipe_type.gtceu.&lt;type&gt;"; "+ .short" is the short name, "+ .desc" the description). */
    public static final String[] RECIPE_TYPE_KEYS = { "gtceu.neutron_irradiation", "gtceu.ion_collision",
            "gtceu.quark_synthesis" };

    /**
     * The light ring (the model's, particle_accelerator.js reads these): at the controller's height, {@code RING_BACK}
     * behind it in the middle of the storage ring, lying flat, along the middle of the empty beam tube (radius 20),
     * {@code RING_WALL} out from the tube's inner face, where its sparks spit off.
     */
    public static final float RING_UP = 0, RING_BACK = 23, RING_RADIUS = 20F, RING_THICKNESS = 0.3F,
            RING_WALL = 2.5F;
    /** How hard its ring glows ({@link ILightRingMachine#ringGlow()}): twice GT's, in the tube and its windows. */
    public static final float RING_GLOW = 2F;

    /** The ring's Xenoxid (mB): what fills the beam tube. */
    public static final int RING_FILL_CAPACITY = 50_000;
    /** Most Xenoxid pulled from the hatch into the ring in a tick. */
    public static final int RING_FILL_RATE = 500;
    /** Xenoxid a run uses up (it takes the heat of the run with it). */
    public static final int LEAK_PER_RUN = 1_000;
    /** The gas that fills the ring (gtceu:xenoxid, AshfallMaterials). */
    public static final Identifier XENOXID = Identifier.fromNamespaceAndPath("gtceu", "xenoxid");

    /**
     * Only starts a run with the ring full of Xenoxid, a field capacity that reaches the recipe's minimum field and
     * the field itself at that minimum: below it the run waits for the field to build.
     */
    public static final RecipeModifier FIELD_GATE = (machine, recipe) -> {
        if (!(machine instanceof ParticleAcceleratorMachine accelerator)) {
            return RecipeModifier.nullWrongType(ParticleAcceleratorMachine.class, machine);
        }
        int min = minField(recipe);
        if (min > accelerator.getFieldCapacity()) {
            return ModifierFunction.cancel(Component.translatable("ashfall.particle_accelerator.field_capacity", min));
        }
        if (accelerator.ringFill < RING_FILL_CAPACITY) {
            return ModifierFunction.cancel(Component.translatable("ashfall.particle_accelerator.ring_empty"));
        }
        if (accelerator.fieldStrength < min) {
            return ModifierFunction.cancel(Component.translatable("ashfall.particle_accelerator.field_low", min));
        }
        return ModifierFunction.IDENTITY;
    };

    /** Colour of the ring: the mode of the run it lit up for (synced; GT does not sync the active recipe type). */
    @SaveField
    @SyncToClient
    private int ringColor = COLORS[0];
    /** Runs completed, for the screen's counter. */
    @SaveField
    private long runs;
    /** The magnetic field (like the fusion reactors'); 0 when the structure breaks. */
    @SaveField
    @SyncToClient
    protected int fieldStrength;
    /** Xenoxid in the ring, mB; lost when the structure breaks. */
    @SaveField
    @SyncToClient
    protected int ringFill;
    private TickableSubscription ringSubs;

    public ParticleAcceleratorMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public String titleKey() {
        return "ashfall.particle_accelerator.console.title";
    }

    @Override
    public int modeColor(int index) {
        return modeColorOf(index);
    }

    /** ARGB colour of a mode (recipe type index): neutrons green, collisions amber, quarks pink. */
    public static int modeColorOf(int index) {
        return COLORS[Math.max(0, Math.min(COLORS.length - 1, index))];
    }

    @Override
    public boolean usesCoolant() {
        return true;
    }

    /** Beam energy in GeV at the hatches' voltage tier: 1 GeV at ZPM, x2 per tier (0 below ZPM). */
    public double getBeamEnergyGeV() {
        if (!isFormed() || energyContainer == null) return 0;
        int tier = GTUtil.getTierByVoltage(energyContainer.getInputVoltage());
        return tier < GTValues.ZPM ? 0 : Math.pow(2, tier - GTValues.ZPM);
    }

    //////////////////////////////////////
    // ****** Magnetic field ******//
    //////////////////////////////////////

    /**
     * The largest field the hatches' tier holds, as the fusion reactors' Mk1 to Mk3 (1,000 / 4,000 / 16,000) one tier
     * up: ZPM or less 1,000, UV 4,000, UHV 16,000, above 64,000.
     */
    public static int fieldCapacity(int tier) {
        if (tier <= GTValues.ZPM) return 1000;
        return switch (tier) {
            case GTValues.UV -> 4000;
            case GTValues.UHV -> 16000;
            default -> 64000;
        };
    }

    /** Field built per tick below the capacity: 1 % of it. */
    public static int fieldRegen(int tier) {
        return fieldCapacity(tier) / 100;
    }

    /** What building the field costs each tick: 1 A of the hatches' voltage (UHV at most). */
    public static long fieldChargeEUt(int tier) {
        return GTValues.V[Math.min(tier, GTValues.UHV)];
    }

    private int hatchTier() {
        return energyContainer == null ? 0 : GTUtil.getTierByVoltage(energyContainer.getInputVoltage());
    }

    public int getFieldCapacity() {
        return isFormed() ? fieldCapacity(hatchTier()) : 0;
    }

    public int getFieldStrength() {
        return fieldStrength;
    }

    public int getRingFill() {
        return ringFill;
    }

    /** The field a run needs to start: its {@code min_field} data, else 1,000. */
    public static int minField(GTRecipe recipe) {
        return recipe.data.contains("min_field") ? recipe.data.getIntOr("min_field", 0) : 1000;
    }

    /** What a run drains: its {@code decay_rate} data, else a quarter of its minimum field. */
    public static int fieldDecay(GTRecipe recipe) {
        return recipe.data.contains("decay_rate") ? recipe.data.getIntOr("decay_rate", 0) : minField(recipe) / 4;
    }

    private void setFieldStrength(int value) {
        value = Math.max(0, Math.min(value, getFieldCapacity()));
        if (fieldStrength != value) {
            fieldStrength = value;
            setChanged();
        }
    }

    private void setRingFill(int value) {
        value = Math.max(0, Math.min(value, RING_FILL_CAPACITY));
        if (ringFill != value) {
            ringFill = value;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!isRemote()) updateRingSubscription();
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        updateRingSubscription();
    }

    @Override
    protected void onStructureInvalid() {
        super.onStructureInvalid();
        setFieldStrength(0);
        setRingFill(0);
        updateRingSubscription();
    }

    private void updateRingSubscription() {
        if (isFormed()) {
            ringSubs = subscribeServerTick(ringSubs, this::ringTick);
        } else if (ringSubs != null) {
            ringSubs.unsubscribe();
            ringSubs = null;
        }
    }

    /** Builds the field from the hatches (also while a run goes on) and fills the ring from the Xenoxid hatch. */
    private void ringTick() {
        if (!isFormed() || !isWorkingEnabled()) return;
        fillRing();
        if (fieldStrength >= getFieldCapacity() || energyContainer == null) return;
        long eut = fieldChargeEUt(hatchTier());
        if (energyContainer.getEnergyStored() >= eut && energyContainer.removeEnergy(eut) > 0) {
            setFieldStrength(fieldStrength + fieldRegen(hatchTier()));
        }
    }

    private void fillRing() {
        int want = Math.min(RING_FILL_RATE, RING_FILL_CAPACITY - ringFill);
        if (want <= 0) return;
        var fluid = BuiltInRegistries.FLUID.getValue(XENOXID);
        if (fluid == null) return;
        for (var part : getParts()) {
            if (!(part instanceof FluidHatchPartMachine hatch) || part instanceof CoolantHatchPartMachine) continue;
            FluidStack drained = hatch.tank.drainInternal(new FluidStack(fluid, want), IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) continue;
            setRingFill(ringFill + drained.getAmount());
            want -= drained.getAmount();
            if (want <= 0) return;
        }
    }

    //////////////////////////////////////
    // ********** Runs ***********//
    //////////////////////////////////////

    @Override
    public boolean beforeWorking(@Nullable GTRecipe recipe) {
        if (recipe == null) return false;
        if (fieldStrength < minField(recipe) || ringFill < RING_FILL_CAPACITY) return false;
        if (!super.beforeWorking(recipe)) return false;
        setFieldStrength(fieldStrength - fieldDecay(recipe));
        setRingFill(ringFill - LEAK_PER_RUN);
        GTRecipeType[] types = getRecipeTypes();
        for (int i = 0; i < types.length; i++) {
            if (types[i] == recipe.recipeType) ringColor = modeColor(i);
        }
        return true;
    }

    @Override
    public void afterWorking() {
        super.afterWorking();
        runs++;
    }

    public long getRuns() {
        return runs;
    }

    public void resetRuns() {
        runs = 0;
    }

    /** EU of one run of the running (or last) recipe. */
    public long getEnergyPerRun() {
        GTRecipe recipe = getRecipeLogic().getLastRecipe();
        return recipe == null ? 0 : RecipeHelper.getRealEUt(recipe).getTotalEU() * recipe.duration;
    }

    /**
     * The items of the recipe the screen shows (the running one, else the last run of the active mode), "id*count"
     * joined by ";": its inputs or its outputs, at most three.
     */
    public String shownRecipeItems(boolean inputs) {
        GTRecipe recipe = getRecipeLogic().getLastRecipe();
        if (recipe == null || recipe.recipeType != getRecipeType()) return "";
        List<Content> contents = (inputs ? recipe.inputs : recipe.outputs)
                .getOrDefault(ItemRecipeCapability.CAP, List.of());
        StringJoiner joined = new StringJoiner(";");
        int shown = 0;
        for (Content content : contents) {
            if (shown >= 3) break;
            ItemStack[] stacks = Contents.items(content);
            if (stacks.length == 0 || stacks[0].isEmpty()) continue;
            Identifier id = BuiltInRegistries.ITEM.getKey(stacks[0].getItem());
            if (id == null) continue;
            joined.add(id + "*" + stacks[0].getCount());
            shown++;
        }
        return joined.toString();
    }

    //////////////////////////////////////
    // ********* Light ring *********//
    //////////////////////////////////////

    @Override
    public boolean isRingLit() {
        return getRecipeLogic().isWorking();
    }

    @Override
    public int getRingColor() {
        return ringColor;
    }

    /** Its own sounds ({@link AshfallSounds}): a charge-up when the ring lights, a whoosh on each flash. */
    @Override
    public SoundEvent ringIgniteSound() {
        return AshfallSounds.ACCELERATOR_IGNITE;
    }

    @Override
    public SoundEvent ringPulseSound() {
        return AshfallSounds.ACCELERATOR_PASS;
    }

    @Override
    public float ringGlow() {
        return RING_GLOW;
    }

    //////////////////////////////////////
    // *********** Screen ***********//
    //////////////////////////////////////

    @Override
    protected Widget createUIWidget() {
        return new SidePanelsPage(AcceleratorConsoleWidget.createPage(this), AcceleratorConsoleWidget.class, AcceleratorConsoleWidget.SidePanel::new);
    }

    @Override
    protected boolean hasSidePanels() {
        return true;
    }

    @Override
    public int consoleLines() {
        return 6;
    }

    @Override
    public List<Component> infoLines() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("ashfall.particle_accelerator.console.beam",
                String.format(Locale.ROOT, "%.0f", getBeamEnergyGeV())));
        FluidStack coolant = getCoolant();
        lines.add(coolant.isEmpty() ? Component.translatable("ashfall.particle_accelerator.console.no_coolant") :
                Component.translatable("ashfall.particle_accelerator.console.coolant",
                        coolant.getHoverName(), ConsoleWidget.compact(getCoolantAmount())));
        lines.add(Component.translatable("ashfall.particle_accelerator.console.field",
                fieldStrength, getFieldCapacity()));
        lines.add(Component.translatable("ashfall.particle_accelerator.console.xenoxid",
                ConsoleWidget.compact(ringFill), ConsoleWidget.compact(RING_FILL_CAPACITY)));
        boolean running = getRecipeLogic().isWorking();
        lines.add(Component.translatable(running ? "ashfall.particle_accelerator.console.beam_on" :
                "ashfall.particle_accelerator.console.beam_off"));
        return lines;
    }
}
