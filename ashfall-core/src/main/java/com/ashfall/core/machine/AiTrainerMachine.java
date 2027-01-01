package com.ashfall.core.machine;

import com.ashfall.core.ui.GuiTextures;
import com.ashfall.core.dynamic.DynMath;
import com.ashfall.core.dynamic.ModelData;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

import com.ashfall.core.ui.ButtonWidget;
import com.ashfall.core.ui.ImageWidget;
import com.ashfall.core.ui.LabelWidget;
import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * AI Trainer (docs/dynamic-recipes.md section 4): 3x3x3. Two number buttons on the screen set the model version (1-10) and
 * the effort (1-5); a blank model card goes in, and the run takes {@link DynMath#trainTicks} ticks at
 * {@link DynMath#trainEut} EU/t, then the trained card comes out with its NBT ({@link ModelData}). The version is limited by the
 * casing level (the energy hatches' tier): {@link DynMath#maxVersionAtLevel}.
 * <p>
 * The recipe ({@code ashfall:ai_training_card}) is one fixed GT recipe of 400 ticks at V[LuV]: the modifier {@link #TRAIN} scales its
 * time and power by the chosen settings, so GT's recipe lookup (which ignores NBT) is never asked to tell two trainings apart.
 * The recipe's computation (32 CWU/t) is not scaled by the settings in this first version.
 */
public class AiTrainerMachine extends AshfallMultiblock {

    /** The base recipe: {@link #BASE_TICKS} ticks at {@link #BASE_EUT} EU/t (docs: 400 ticks, V[LuV]). */
    public static final int BASE_TICKS = 400;
    public static final long BASE_EUT = DynMath.volt(DynMath.LUV);
    /** The CWU/t of the base recipe (GenAiTraining). */
    public static final int BASE_CWUT = 32;
    private static final Identifier CARD = Identifier.fromNamespaceAndPath("ashfall", "ai_model_card");

    @SaveField
    @SyncToClient
    private int version = 1;
    @SaveField
    @SyncToClient
    private int effort = 1;

    /** The settings the run in progress was set up with (the buttons can be pressed while it runs); 0 before the first run. */
    private int runVersion, runEffort;
    /** The version limit that made the last setup fail, 0 if it did not fail. */
    @SyncToClient
    private int refusedVersion;

    public AiTrainerMachine(BlockEntityCreationInfo holder) {
        super(holder, new TrainerRecipeLogic());
    }

    public int getVersion() {
        return version;
    }

    public int getEffort() {
        return effort;
    }

    /** The casing level (LuV = 0) given by the energy hatches' voltage; -1 without a hatch or below LuV. */
    public int casingLevel() {
        if (energyContainer == null) return -1;
        return DynMath.tierOfVoltage(energyContainer.getInputVoltage()) - DynMath.LUV;
    }

    /** Highest version this machine's casings allow now (at least 1, so a LuV machine always trains). */
    public int maxVersion() {
        return Math.max(1, DynMath.maxVersionAtLevel(Math.max(0, casingLevel())));
    }

    private void setVersion(int v) {
        version = Math.max(DynMath.MIN_VERSION, Math.min(maxVersion(), v));
    }

    private void setEffort(int e) {
        effort = Math.max(DynMath.MIN_EFFORT, Math.min(DynMath.MAX_EFFORT, e));
    }

    /** EU/t the hatches can give (voltage x amperage), 0 without one. */
    long supply() {
        return energyContainer == null ? 0 : energyContainer.getInputVoltage() * energyContainer.getInputAmperage();
    }

    /**
     * Scales the base recipe's time and power by the chosen version and effort, and its computation by the model's need. A version
     * the casings do not allow is refused (the screen says so). When the training wants more EU/t than the hatches give, it is
     * run slower on the power there is (same total energy) instead of stalling.
     */
    public static final RecipeModifier TRAIN = (machine, recipe) -> {
        if (!(machine instanceof AiTrainerMachine trainer)) {
            return RecipeModifier.nullWrongType(AiTrainerMachine.class, machine);
        }
        int version = trainer.version, effort = trainer.effort;
        if (version > trainer.maxVersion()) {
            trainer.refusedVersion = trainer.maxVersion();
            return ModifierFunction.NULL;
        }
        trainer.refusedVersion = 0;
        long wanted = DynMath.trainEut(version, effort);
        double fit = DynMath.supplyFit(wanted, trainer.supply());
        double time = (double) DynMath.trainTicks(version, effort) / BASE_TICKS / fit;
        double power = (double) wanted * fit / BASE_EUT;
        double cwu = (double) DynMath.trainCwut(version, effort) / BASE_CWUT;
        // the run's settings are fixed here, when the run is set up
        trainer.runVersion = version;
        trainer.runEffort = effort;
        return ModifierFunction.builder().durationMultiplier(time).eutMultiplier(power)
                .tickInputModifier(ContentModifier.multiplier(cwu)).build();
    };

    //////////////////////////////////////
    // ********* The screen ********//
    //////////////////////////////////////

    @Override
    protected Widget createSideWidget() {
        WidgetGroup group = new WidgetGroup(0, 0, 150, 108);
        group.setBackground(GuiTextures.BACKGROUND);
        group.addWidget(new LabelWidget(6, 5, "ashfall.ai_trainer.title"));
        // version
        group.addWidget(new LabelWidget(6, 18, () -> Component.translatable("ashfall.ai_trainer.version",
                version, maxVersion()).getString()));
        group.addWidget(new ButtonWidget(6, 30, 20, 14, GuiTextures.BUTTON, c -> {
            if (!c.isRemote) setVersion(version - 1);
        }).setHoverTooltips(Component.translatable("ashfall.ai_trainer.lower")));
        group.addWidget(new ButtonWidget(70, 30, 20, 14, GuiTextures.BUTTON, c -> {
            if (!c.isRemote) setVersion(version + 1);
        }).setHoverTooltips(Component.translatable("ashfall.ai_trainer.higher")));
        group.addWidget(new LabelWidget(12, 33, () -> "-"));
        group.addWidget(new LabelWidget(77, 33, () -> "+"));
        // effort
        group.addWidget(new LabelWidget(6, 48, () -> Component.translatable("ashfall.ai_trainer.effort",
                effort, DynMath.MAX_EFFORT).getString()));
        group.addWidget(new ButtonWidget(6, 60, 20, 14, GuiTextures.BUTTON, c -> {
            if (!c.isRemote) setEffort(effort - 1);
        }).setHoverTooltips(Component.translatable("ashfall.ai_trainer.lower")));
        group.addWidget(new ButtonWidget(70, 60, 20, 14, GuiTextures.BUTTON, c -> {
            if (!c.isRemote) setEffort(effort + 1);
        }).setHoverTooltips(Component.translatable("ashfall.ai_trainer.higher")));
        group.addWidget(new LabelWidget(12, 63, () -> "-"));
        group.addWidget(new LabelWidget(77, 63, () -> "+"));
        // what it will give
        group.addWidget(new LabelWidget(6, 78, () -> {
            int score = DynMath.score(version, effort);
            if (refusedVersion > 0) return Component.translatable("ashfall.ai_trainer.refused", refusedVersion).getString();
            return Component.translatable("ashfall.ai_trainer.score", score).getString() +
                    (score >= DynMath.APPROVED_SCORE ? " (approved)" : "");
        }));
        group.addWidget(new LabelWidget(6, 90, () -> Component.translatable("ashfall.ai_trainer.run",
                DynMath.trainTicks(version, effort) / 20, DynMath.trainEut(version, effort), DynMath.trainCwut(version, effort))
                .getString()));
        return group;
    }

    //////////////////////////////////////
    // ********* The result ********//
    //////////////////////////////////////

    /** Writes the trained model into the card the run just put out (an {@code ashfall:ai_model_card} without NBT). */
    void stampCards(int version, int effort) {
        if (!(getLevel() instanceof ServerLevel level)) return;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.OUT, ItemRecipeCapability.CAP)) {
            if (!(handler instanceof NotifiableItemStackHandler items)) continue;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.storage.getStackInSlot(i);
                if (stack.isEmpty() || ModelData.isTrained(stack) ||
                        !CARD.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) continue;
                ItemStack trained = stack.copy();
                long seed = DynMath.mix(level.getSeed() * 31 + getBlockPos().asLong() * 31 + level.getGameTime() + i);
                ModelData.write(trained, version, effort, seed, 0);
                items.storage.setStackInSlot(i, trained);
            }
        }
    }

    /** Recipe logic of the trainer: when the run finishes, the card it made gets its model. */
    public static class TrainerRecipeLogic extends RecipeLogic {



        @Override
        public void onRecipeFinish() {
            AiTrainerMachine trainer = (AiTrainerMachine) getRLMachine();
            GTRecipe finished = lastRecipe;
            int version = trainer.runVersion, effort = trainer.runEffort;
            super.onRecipeFinish();
            if (finished != null && version > 0) trainer.stampCards(version, effort);
        }
    }
}
