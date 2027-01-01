package com.gregtechceu.gtceu.common.machine.multiblock.electric;

import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IFusionCasingType;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.ITieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IAuxiliaryPowerPart;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.OverclockingLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.gui.GTRecipeViewerWidget;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.common.block.FusionCasingBlock;
import com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import brachy.modularui.api.drawable.Text;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.value.sync.BooleanSyncValue;
import brachy.modularui.value.sync.IntSyncValue;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widgets.TextWidget;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2IntAVLTreeMap;
import it.unimi.dsi.fastutil.longs.Long2IntSortedMap;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.recipe.OverclockingLogic.PERFECT_HALF_DURATION_FACTOR;
import static com.gregtechceu.gtceu.api.recipe.OverclockingLogic.PERFECT_HALF_VOLTAGE_FACTOR;
import static com.gregtechceu.gtceu.common.data.GTBlocks.*;

@ParametersAreNonnullByDefault
public class FusionReactorMachine extends WorkableElectricMultiblockMachine implements ITieredMachine {

    // Standard OC used for Fusion
    public static final OverclockingLogic FUSION_OC = OverclockingLogic.create(PERFECT_HALF_DURATION_FACTOR,
            PERFECT_HALF_VOLTAGE_FACTOR, false);

    // Max EU -> Tier map, used to find minimum tier needed for X EU to start
    private static final Long2IntSortedMap FUSION_ENERGY = new Long2IntAVLTreeMap();
    // Tier -> Suffix map, i.e. LuV -> MKI
    private static final Int2ObjectMap<String> FUSION_NAMES = new Int2ObjectArrayMap<>(4);
    // Minimum registered fusion reactor tier
    private static int MINIMUM_TIER = MAX;

    @Getter
    private final int tier;
    /**
     * The largest reaction (its {@code eu_to_start} data) an MK1 to MK3 can run is 160 M, 320 M and 640 M. That start
     * energy is no buffer: it only says which reactor class a reaction needs and, divided by {@link #EU_PER_FIELD}, the
     * magnetic field it needs when the recipe names no {@code min_field} of its own.
     */
    public static final long MAX_START_EU = 640_000_000L;
    /** EU of start class per point of minimum field, for a recipe without {@code min_field}: 160 M is 1,000 field. */
    public static final long EU_PER_FIELD = 160_000L;
    /** The part of a reaction's minimum field a run drains, as 1 / this, for a recipe without {@code decay_rate}. */
    public static final int FIELD_DECAY_DIVISOR = 4;
    /** Most energy hatches in Primary mode, and most laser hatches. */
    public static final int MAX_PRIMARY_ENERGY_HATCHES = 2;
    public static final int MAX_LASER_HATCHES = 1;

    /**
     * The magnetic field (adapted from CosmicCore's {@code MagneticFieldMachine}, LGPL-3.0): the reactor builds it from
     * its energy hatches, a reaction starts only at its minimum field and each run drains a part of it. It collapses with
     * the structure.
     */
    @Getter
    @SaveField
    protected int fieldStrength = 0;
    @Nullable
    protected TickableSubscription fieldSubs;

    // Used for rendering
    @Getter
    @SyncToClient
    private int color = 0xFFFFFFFF;
    public float delta = 0;
    public int lastColor = -1;

    public FusionReactorMachine(BlockEntityCreationInfo info, int tier) {
        super(info);
        this.tier = tier;
    }

    //////////////////////////////////////
    // ***** Magnetic field ******//
    //////////////////////////////////////

    /** The largest field a reactor of this tier holds: 1,000 / 4,000 / 16,000 for the MK1 / MK2 / MK3. */
    public static int fieldCapacity(int tier) {
        return switch (tier) {
            case LuV -> 1000;
            case ZPM -> 4000;
            case UV -> 16000;
            default -> 64000;
        };
    }

    /** Field built per tick while the reactor is below its capacity (1 % of the capacity). */
    public static int fieldRegen(int tier) {
        return fieldCapacity(tier) / 100;
    }

    /** What building the field costs each tick: 1 A of the reactor's voltage (UV at most). */
    public static long fieldChargeEUt(int tier) {
        return GTValues.V[Math.min(tier, UV)];
    }

    public int getFieldCapacity() {
        return fieldCapacity(tier);
    }

    /** The field a reaction needs to start: its {@code min_field} data, else its start class over EU_PER_FIELD. */
    public static int minField(GTRecipe recipe) {
        return recipe.data.getInt("min_field")
                .orElseGet(() -> (int) Math.max(1, recipe.data.getLongOr("eu_to_start", 0L) / EU_PER_FIELD));
    }

    /** What a run of the reaction drains: its {@code decay_rate} data, else a quarter of its minimum field. */
    public static int fieldDecay(GTRecipe recipe) {
        return recipe.data.getInt("decay_rate").orElseGet(() -> minField(recipe) / FIELD_DECAY_DIVISOR);
    }

    private void setFieldStrength(int value) {
        value = Math.clamp(value, 0, getFieldCapacity());
        if (fieldStrength != value) {
            fieldStrength = value;
            setChanged();
        }
    }

    public int countPrimaryEnergyHatches() {
        int count = 0;
        for (var part : getParts()) {
            if (part instanceof IAuxiliaryPowerPart hatch && !hatch.isAuxiliaryInput()) count++;
        }
        return count;
    }

    public int countLaserHatches() {
        int count = 0;
        for (var part : getParts()) {
            if (part instanceof LaserHatchPartMachine) count++;
        }
        return count;
    }

    /** The structure takes any number of energy hatches. Only two may be Primary, the rest must be Auxiliary. */
    public boolean isPowerLayoutValid() {
        return countPrimaryEnergyHatches() <= MAX_PRIMARY_ENERGY_HATCHES && countLaserHatches() <= MAX_LASER_HATCHES;
    }

    /** The auxiliary hatches pay for the field when there are any, else the primary hatches do. */
    private boolean payForField(long eut) {
        if (hasAuxiliary()) return drawAuxiliary(eut);
        return energyContainer != null && energyContainer.getEnergyStored() >= eut &&
                energyContainer.removeEnergy(eut) > 0;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!isRemote()) updateFieldSubscription();
    }

    @Override
    public void formStructure(@NotNull String substructureName) {
        super.formStructure(substructureName);
        updateFieldSubscription();
    }

    @Override
    public void invalidateStructure(String name) {
        super.invalidateStructure(name);
        setFieldStrength(0);
        updateFieldSubscription();
    }

    protected void updateFieldSubscription() {
        if (isFormed()) {
            fieldSubs = subscribeServerTick(fieldSubs, this::fieldTick);
        } else if (fieldSubs != null) {
            fieldSubs.unsubscribe();
            fieldSubs = null;
        }
    }

    /** Builds the field, also while a reaction runs. A full field draws nothing. */
    protected void fieldTick() {
        if (!isFormed() || !recipeLogic.isWorkingEnabled() || fieldStrength >= getFieldCapacity()) return;
        if (!isPowerLayoutValid()) return;
        if (payForField(fieldChargeEUt(tier))) {
            setFieldStrength(fieldStrength + fieldRegen(tier));
            // a reaction may have been waiting for the field
            recipeLogic.updateTickSubscription();
        }
    }

    //////////////////////////////////////
    // ***** Recipe Logic ******//
    //////////////////////////////////////

    @Override
    public boolean beforeWorking(@Nullable GTRecipe recipe) {
        if (recipe == null || fieldStrength < minField(recipe)) return false;
        if (!super.beforeWorking(recipe)) return false;
        setFieldStrength(fieldStrength - fieldDecay(recipe));
        return true;
    }

    /**
     * Recipe Modifier for <b>Fusion Reactors</b> - can be used as a valid {@link RecipeModifier}
     * <p>
     * A reaction needs a reactor of a class that can start it (its recipe tier, and its {@code eu_to_start} data against
     * the largest start a tier holds), a field capacity that reaches its minimum field, and the field itself: below the
     * minimum the reaction waits for the field to build. Then {@link FusionReactorMachine#FUSION_OC} applies.
     * </p>
     * 
     * @param machine a {@link FusionReactorMachine}
     * @param recipe  recipe
     * @return A {@link ModifierFunction} for the given Fusion Reactor and recipe
     */
    public static ModifierFunction recipeModifier(MetaMachine machine, GTRecipe recipe) {
        if (!(machine instanceof FusionReactorMachine fusionReactorMachine)) {
            return RecipeModifier.nullWrongType(FusionReactorMachine.class, machine);
        }
        if (RecipeHelper.getRecipeEUtTier(recipe) > fusionReactorMachine.getTier() ||
                !recipe.data.contains("eu_to_start") ||
                recipe.data.getLongOr("eu_to_start", 0L) > Math.min(MAX_START_EU,
                        calculateEnergyStorageFactor(fusionReactorMachine.getTier(), 16)) ||
                minField(recipe) > fusionReactorMachine.getFieldCapacity()) {
            return ModifierFunction
                    .cancel(Component.translatable("gui.gtceu.recipe_modifier.insufficient_eu_to_start_fusion"));
        }

        if (!fusionReactorMachine.isPowerLayoutValid()) {
            return ModifierFunction.cancel(Component.translatable("gui.gtceu.machine.fusion_reactor.too_many_hatches"));
        }
        if (fusionReactorMachine.fieldStrength < minField(recipe)) {
            return ModifierFunction.cancel(Component.translatable("gui.gtceu.machine.fusion_reactor.field_low",
                    minField(recipe)));
        }
        return FUSION_OC.getModifier(machine, recipe, fusionReactorMachine.getMaxVoltage(), false);
    }

    @Override
    public boolean onWorking() {
        GTRecipe recipe = recipeLogic.getLastUnrolledRecipe();
        assert recipe != null;
        if (color == -1) {
            if (!recipe.getOutputContents(FluidRecipeCapability.CAP).isEmpty()) {
                var stack = GTIngredients.stacks(FluidRecipeCapability.CAP
                        .of(recipe.getOutputContents(FluidRecipeCapability.CAP).getFirst().content()))[0];
                int newColor = 0xFF000000 | GTUtil.getFluidColor(stack);
                if (!Objects.equals(color, newColor)) {
                    color = newColor;
                    syncDataHolder.markClientSyncFieldDirty("color");
                }
            }
        }
        return super.onWorking();
    }

    @Override
    public void recipeLogicStatusChanged(RecipeLogic.Status oldStatus, RecipeLogic.Status newStatus) {
        super.recipeLogicStatusChanged(oldStatus, newStatus);
        if (newStatus == RecipeLogic.Status.WAITING) {
            color = -1;
            syncDataHolder.markClientSyncFieldDirty("color");
        }
    }

    @Override
    public void afterWorking() {
        super.afterWorking();
        color = -1;
        syncDataHolder.markClientSyncFieldDirty("color");
    }

    @Override
    public long getMaxVoltage() {
        return Math.min(GTValues.V[tier], super.getMaxVoltage());
    }

    //////////////////////////////////////
    // ******** GUI *********//

    public static void addEUToStartLabel(GTRecipe recipe, GTRecipeViewerWidget widget) {
        long euToStart = recipe.data.getLongOr("eu_to_start", 0L);
        if (euToStart <= 0) return;
        int recipeTier = RecipeHelper.getPreOCRecipeEuTier(recipe);
        int fusionTier = findCeilingTier(euToStart);
        int tier = Math.max(MINIMUM_TIER, Math.max(recipeTier, fusionTier));
        widget.textComponents.child(new TextWidget<>(
                Text.lang("gui.gtceu.machine.fusion_reactor.recipe_field", FormattingUtil.formatNumbers(minField(recipe)),
                        FUSION_NAMES.get(tier))));
    }

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        var widgets = super.getWidgetsForDisplay(syncManager);

        BooleanSyncValue formed = syncManager.getOrCreateSyncHandler("isFormed", BooleanSyncValue.class,
                () -> new BooleanSyncValue(this::isFormed));
        BooleanSyncValue layoutValid = new BooleanSyncValue(this::isPowerLayoutValid);
        IntSyncValue field = new IntSyncValue(this::getFieldStrength);
        IntSyncValue reactionField = new IntSyncValue(() -> {
            var last = recipeLogic.getLastRecipe();
            return last == null ? 0 : minField(last);
        });
        IntSyncValue reactionDecay = new IntSyncValue(() -> {
            var last = recipeLogic.getLastRecipe();
            return last == null ? 0 : fieldDecay(last);
        });
        syncManager.syncValue("layoutValid", layoutValid);
        syncManager.syncValue("fieldStrength", field);
        syncManager.syncValue("reactionField", reactionField);
        syncManager.syncValue("reactionDecay", reactionDecay);

        widgets.add(Text.lang("gui.gtceu.machine.fusion_reactor.too_many_hatches").asWidget()
                .setEnabledIf(w -> formed.getBoolValue() && !layoutValid.getBoolValue()));
        widgets.add(Text.dynamic(() -> Component.translatable("gui.gtceu.machine.fusion_reactor.field",
                Component.literal(FormattingUtil.formatNumbers(field.getIntValue())).withStyle(ChatFormatting.GOLD),
                FormattingUtil.formatNumbers(getFieldCapacity()), fieldRegen(tier)))
                .asWidget().setEnabledIf(w -> formed.getBoolValue()));
        widgets.add(Text.lang("gui.gtceu.machine.fusion_reactor.field_charging", GTValues.VNF[Math.min(tier, UV)])
                .asWidget().setEnabledIf(w -> formed.getBoolValue() && field.getIntValue() < getFieldCapacity()));
        widgets.add(Text.dynamic(() -> Component.translatable("gui.gtceu.machine.fusion_reactor.field_recipe",
                FormattingUtil.formatNumbers(reactionField.getIntValue()),
                FormattingUtil.formatNumbers(reactionDecay.getIntValue())))
                .asWidget().setEnabledIf(w -> formed.getBoolValue() && reactionField.getIntValue() > 0));

        return widgets;
    }

    //////////////////////////////////////
    // ******** MISC *********//
    //////////////////////////////////////
    public static void registerFusionTier(int tier, String name) {
        long maxEU = calculateEnergyStorageFactor(tier, 16);
        FUSION_ENERGY.put(maxEU, tier);
        FUSION_NAMES.put(tier, name);
        MINIMUM_TIER = Math.min(tier, MINIMUM_TIER);
    }

    private static int findCeilingTier(long euToStart) {
        long key;
        // tail = submap where all keys are >= EU to start
        // if tail is empty, then EU is greater than all the EU values, so we choose the last key
        // otherwise we want the first key in the tail map
        var tail = FUSION_ENERGY.tailMap(euToStart);
        if (tail.isEmpty()) key = FUSION_ENERGY.lastLongKey();
        else key = tail.firstLongKey();
        return FUSION_ENERGY.get(key);
    }

    public static long calculateEnergyStorageFactor(int tier, int energyInputAmount) {
        return energyInputAmount * (long) Math.pow(2, tier - LuV) * 10000000L;
    }

    public static Block getCasingState(int tier) {
        return switch (tier) {
            case LuV -> FUSION_CASING.get();
            case ZPM -> FUSION_CASING_MK2.get();
            default -> FUSION_CASING_MK3.get();
        };
    }

    public static Block getCoilState(int tier) {
        if (tier == GTValues.LuV)
            return SUPERCONDUCTING_COIL.get();

        return FUSION_COIL.get();
    }

    public static IFusionCasingType getCasingType(int tier) {
        return switch (tier) {
            case LuV -> FusionCasingBlock.CasingType.FUSION_CASING;
            case ZPM -> FusionCasingBlock.CasingType.FUSION_CASING_MK2;
            case UV -> FusionCasingBlock.CasingType.FUSION_CASING_MK3;
            default -> FusionCasingBlock.CasingType.FUSION_CASING;
        };
    }
}
