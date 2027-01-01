package com.ashfall.core.machine;

import com.ashfall.core.ui.GuiTextures;
import com.ashfall.core.dynamic.BlueprintData;
import com.ashfall.core.dynamic.DynMath;
import com.ashfall.core.dynamic.ModelData;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.ashfall.core.ui.SlotWidget;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

import com.ashfall.core.ui.ImageWidget;
import com.ashfall.core.ui.LabelWidget;
import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * AI Matrix (docs/dynamic-recipes.md section 6): 3x3x3. Two slots on its screen hold a model card and a blueprint (both kept,
 * never consumed: the recipes name them as not consumed inputs, as the Agriculture Simulation Bed does its seed). Every run is one
 * improvement step of the blueprint: the {@link #STEP} modifier sets the run's time and power from the blueprint's step count and
 * the card's score ({@link DynMath#stepTicks}, {@link DynMath#stepEut}), and refuses a step whose power is above the energy cap
 * of the casing level ({@link DynMath#matrixCap}); when the run finishes the blueprint's quality and step count are written.
 * <p>
 * One fixed recipe per blueprint family (GT's recipe lookup ignores NBT), 600 ticks at V[LuV] as the base.
 */
public class AiMatrixMachine extends AshfallMultiblock {

    public static final int BASE_TICKS = 600;
    public static final long BASE_EUT = DynMath.volt(DynMath.LUV);

    @SaveField
    public final NotifiableItemStackHandler cardSlot;
    @SaveField
    public final NotifiableItemStackHandler blueprintSlot;

    /** The step and score the run in progress was set up with; -1 before the first run. */
    private int runSteps = -1, runScore;

    public AiMatrixMachine(BlockEntityCreationInfo holder) {
        super(holder, new MatrixRecipeLogic());
        cardSlot = attachTrait(new NotifiableItemStackHandler(1, IO.IN, IO.NONE)
                .setFilter(s -> !s.isEmpty() && is(s, "ai_model_card")));
        blueprintSlot = attachTrait(new NotifiableItemStackHandler(1, IO.IN, IO.NONE)
                .setFilter(s -> !s.isEmpty() && is(s, "blueprint_") && !is(s, "blueprint_blank")));
    }

    private static boolean is(ItemStack stack, String prefix) {
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null && "ashfall".equals(key.getNamespace()) && key.getPath().startsWith(prefix);
    }

    /** The casing level (LuV = 0) given by the energy hatches' voltage; -1 without a hatch or below LuV. */
    public int casingLevel() {
        if (energyContainer == null) return -1;
        return DynMath.tierOfVoltage(energyContainer.getInputVoltage()) - DynMath.LUV;
    }

    /** The reason the next step cannot run, as a lang key; null when it can. */
    public String blocked() {
        ItemStack bp = blueprintSlot.storage.getStackInSlot(0), card = cardSlot.storage.getStackInSlot(0);
        if (card.isEmpty() || !ModelData.isTrained(card)) return "ashfall.ai_matrix.no_card";
        if (bp.isEmpty()) return "ashfall.ai_matrix.no_blueprint";
        CompoundTag t = BlueprintData.of(bp);
        if (t == null) return "ashfall.ai_matrix.unresolved";
        int score = ModelData.score(card);
        if (DynMath.stepEut(BlueprintData.steps(t), score) > DynMath.matrixCap(Math.max(0, casingLevel()))) {
            return "ashfall.ai_matrix.cap";
        }
        return null;
    }

    /** Scales the base recipe by the blueprint's next step; refuses a step above the casing level's energy cap. */
    public static final RecipeModifier STEP = (machine, recipe) -> {
        if (!(machine instanceof AiMatrixMachine matrix)) {
            return RecipeModifier.nullWrongType(AiMatrixMachine.class, machine);
        }
        if (matrix.blocked() != null) return ModifierFunction.NULL;
        ItemStack bp = matrix.blueprintSlot.storage.getStackInSlot(0);
        int steps = BlueprintData.steps(BlueprintData.of(bp));
        int score = ModelData.score(matrix.cardSlot.storage.getStackInSlot(0));
        long wanted = DynMath.stepEut(steps, score);
        long supply = matrix.energyContainer == null ? 0 :
                matrix.energyContainer.getInputVoltage() * matrix.energyContainer.getInputAmperage();
        // slower on the power there is (same energy) instead of a stalled run
        double fit = DynMath.supplyFit(wanted, supply);
        double time = (double) DynMath.stepTicks(steps, score) / BASE_TICKS / fit;
        double power = (double) wanted * fit / BASE_EUT;
        matrix.runSteps = steps;
        matrix.runScore = score;
        return ModifierFunction.builder().durationMultiplier(time).eutMultiplier(power).build();
    };

    /** Writes the step into the blueprint: the new quality (by the step number, the card's score and the blueprint's affinity) and one step more. */
    void applyStep(int steps, int score) {
        ItemStack bp = blueprintSlot.storage.getStackInSlot(0);
        CompoundTag t = BlueprintData.of(bp);
        if (t == null || BlueprintData.steps(t) != steps) return;
        ItemStack improved = bp.copy();
        CompoundTag tag = BlueprintData.of(improved);
        int quality = DynMath.stepQuality(BlueprintData.quality(tag), steps, score, BlueprintData.affinity(tag, 2));
        BlueprintData.improve(tag, quality);
        blueprintSlot.storage.setStackInSlot(0, improved);
    }

    //////////////////////////////////////
    // ********* The screen ********//
    //////////////////////////////////////

    @Override
    protected Widget createSideWidget() {
        WidgetGroup group = new WidgetGroup(0, 0, 120, 108);
        group.setBackground(GuiTextures.BACKGROUND);
        group.addWidget(new LabelWidget(6, 5, "ashfall.ai_matrix.title"));
        group.addWidget(new LabelWidget(6, 18, "ashfall.ai_matrix.card"));
        group.addWidget(new SlotWidget(cardSlot.storage, 0, 6, 28, true, true)
                .setBackgroundTexture(GuiTextures.SLOT)
                .setHoverTooltips(Component.translatable("ashfall.ai_matrix.card_tooltip")));
        group.addWidget(new LabelWidget(66, 18, "ashfall.ai_matrix.blueprint"));
        group.addWidget(new SlotWidget(blueprintSlot.storage, 0, 66, 28, true, true)
                .setBackgroundTexture(GuiTextures.SLOT)
                .setHoverTooltips(Component.translatable("ashfall.ai_matrix.blueprint_tooltip")));
        group.addWidget(new LabelWidget(6, 52, () -> {
            ItemStack bp = blueprintSlot.storage.getStackInSlot(0), card = cardSlot.storage.getStackInSlot(0);
            CompoundTag t = BlueprintData.of(bp);
            if (t == null || !ModelData.isTrained(card)) return "";
            return Component.translatable("ashfall.ai_matrix.quality", BlueprintData.quality(t) / 10.0,
                    BlueprintData.steps(t)).getString();
        }));
        group.addWidget(new LabelWidget(6, 64, () -> {
            ItemStack bp = blueprintSlot.storage.getStackInSlot(0), card = cardSlot.storage.getStackInSlot(0);
            CompoundTag t = BlueprintData.of(bp);
            if (t == null || !ModelData.isTrained(card)) return "";
            int steps = BlueprintData.steps(t), score = ModelData.score(card);
            return Component.translatable("ashfall.ai_matrix.next", DynMath.stepEut(steps, score),
                    DynMath.stepTicks(steps, score) / 20).getString();
        }));
        group.addWidget(new LabelWidget(6, 76, () -> Component.translatable("ashfall.ai_matrix.cap_line",
                DynMath.matrixCap(Math.max(0, casingLevel()))).getString()));
        group.addWidget(new LabelWidget(6, 90, () -> {
            String why = blocked();
            return why == null ? "" : Component.translatable(why).getString();
        }));
        return group;
    }

    //////////////////////////////////////
    // ********* The result ********//
    //////////////////////////////////////

    /** Recipe logic of the matrix: when the run finishes, the blueprint is improved by the step it ran. */
    public static class MatrixRecipeLogic extends RecipeLogic {



        @Override
        public void onRecipeFinish() {
            AiMatrixMachine matrix = (AiMatrixMachine) getRLMachine();
            int steps = matrix.runSteps, score = matrix.runScore;
            super.onRecipeFinish();
            if (steps >= 0 && lastRecipe != null) matrix.applyStep(steps, score);
        }
    }
}
