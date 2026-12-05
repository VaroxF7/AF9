package com.af9.core.machine;

import com.af9.core.dynamic.DynMath;
import com.af9.core.dynamic.ModelData;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;

import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ImageWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * AI Trainer (docs/dynamic-recipes.md section 4): 3x3x3. Two number buttons on the screen set the model version (1-10) and
 * the effort (1-5); a blank model card goes in, and the run takes {@link DynMath#trainTicks} ticks at
 * {@link DynMath#trainEut} EU/t, then the trained card comes out with its NBT ({@link ModelData}). The version is limited by the
 * casing level (the energy hatches' tier): {@link DynMath#maxVersionAtLevel}.
 * <p>
 * The recipe ({@code af9:ai_training_card}) is one fixed GT recipe of 400 ticks at V[LuV]: the modifier {@link #TRAIN} scales its
 * time and power by the chosen settings, so GT's recipe lookup (which ignores NBT) is never asked to tell two trainings apart.
 * The recipe's computation (32 CWU/t) is not scaled by the settings in this first version.
 */
public class AiTrainerMachine extends WorkableElectricMultiblockMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(AiTrainerMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** The base recipe: {@link #BASE_TICKS} ticks at {@link #BASE_EUT} EU/t (docs: 400 ticks, V[LuV]). */
    public static final int BASE_TICKS = 400;
    public static final long BASE_EUT = DynMath.volt(DynMath.LUV);
    /** The CWU/t of the base recipe (GenAiTraining). */
    public static final int BASE_CWUT = 32;
    private static final ResourceLocation CARD = new ResourceLocation("af9", "ai_model_card");

    @Persisted
    @DescSynced
    private int version = 1;
    @Persisted
    @DescSynced
    private int effort = 1;

    /** The settings the run in progress was set up with (the buttons can be pressed while it runs); 0 before the first run. */
    private int runVersion, runEffort;
    /** The version limit that made the last setup fail, 0 if it did not fail. */
    @DescSynced
    private int refusedVersion;

    public AiTrainerMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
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
    public Widget createUIWidget() {
        Widget screen = super.createUIWidget();
        if (screen instanceof WidgetGroup group) {
            int px = group.getSize().width + 4, py = group.getSize().height - 110;
            group.addWidget(new ImageWidget(px, py, 150, 108, GuiTextures.BACKGROUND));
            group.addWidget(new LabelWidget(px + 6, py + 5, "af9.ai_trainer.title"));
            // version
            group.addWidget(new LabelWidget(px + 6, py + 18, () -> Component.translatable("af9.ai_trainer.version",
                    version, maxVersion()).getString()));
            group.addWidget(new ButtonWidget(px + 6, py + 30, 20, 14, GuiTextures.BUTTON, c -> {
                if (!c.isRemote) setVersion(version - 1);
            }).setHoverTooltips(Component.translatable("af9.ai_trainer.lower")));
            group.addWidget(new ButtonWidget(px + 70, py + 30, 20, 14, GuiTextures.BUTTON, c -> {
                if (!c.isRemote) setVersion(version + 1);
            }).setHoverTooltips(Component.translatable("af9.ai_trainer.higher")));
            group.addWidget(new LabelWidget(px + 12, py + 33, () -> "-"));
            group.addWidget(new LabelWidget(px + 77, py + 33, () -> "+"));
            // effort
            group.addWidget(new LabelWidget(px + 6, py + 48, () -> Component.translatable("af9.ai_trainer.effort",
                    effort, DynMath.MAX_EFFORT).getString()));
            group.addWidget(new ButtonWidget(px + 6, py + 60, 20, 14, GuiTextures.BUTTON, c -> {
                if (!c.isRemote) setEffort(effort - 1);
            }).setHoverTooltips(Component.translatable("af9.ai_trainer.lower")));
            group.addWidget(new ButtonWidget(px + 70, py + 60, 20, 14, GuiTextures.BUTTON, c -> {
                if (!c.isRemote) setEffort(effort + 1);
            }).setHoverTooltips(Component.translatable("af9.ai_trainer.higher")));
            group.addWidget(new LabelWidget(px + 12, py + 63, () -> "-"));
            group.addWidget(new LabelWidget(px + 77, py + 63, () -> "+"));
            // what it will give
            group.addWidget(new LabelWidget(px + 6, py + 78, () -> {
                int score = DynMath.score(version, effort);
                if (refusedVersion > 0) return Component.translatable("af9.ai_trainer.refused", refusedVersion).getString();
                return Component.translatable("af9.ai_trainer.score", score).getString() +
                        (score >= DynMath.APPROVED_SCORE ? " (approved)" : "");
            }));
            group.addWidget(new LabelWidget(px + 6, py + 90, () -> Component.translatable("af9.ai_trainer.run",
                    DynMath.trainTicks(version, effort) / 20, DynMath.trainEut(version, effort), DynMath.trainCwut(version, effort))
                    .getString()));
        }
        return screen;
    }

    //////////////////////////////////////
    // ********* The result ********//
    //////////////////////////////////////

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new TrainerRecipeLogic(this);
    }

    /** Writes the trained model into the card the run just put out (an {@code af9:ai_model_card} without NBT). */
    void stampCards(int version, int effort) {
        if (!(getLevel() instanceof ServerLevel level)) return;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.OUT, ItemRecipeCapability.CAP)) {
            if (!(handler instanceof NotifiableItemStackHandler items)) continue;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.storage.getStackInSlot(i);
                if (stack.isEmpty() || ModelData.isTrained(stack) ||
                        !CARD.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) continue;
                ItemStack trained = stack.copy();
                long seed = DynMath.mix(level.getSeed() * 31 + getPos().asLong() * 31 + level.getGameTime() + i);
                ModelData.write(trained, version, effort, seed, 0);
                items.storage.setStackInSlot(i, trained);
            }
        }
    }

    /** Recipe logic of the trainer: when the run finishes, the card it made gets its model. */
    public static class TrainerRecipeLogic extends RecipeLogic {

        protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
                TrainerRecipeLogic.class, RecipeLogic.MANAGED_FIELD_HOLDER);

        private final AiTrainerMachine trainer;

        public TrainerRecipeLogic(AiTrainerMachine trainer) {
            super(trainer);
            this.trainer = trainer;
        }

        @Override
        public ManagedFieldHolder getFieldHolder() {
            return MANAGED_FIELD_HOLDER;
        }

        @Override
        public void onRecipeFinish() {
            GTRecipe finished = lastRecipe;
            int version = trainer.runVersion, effort = trainer.runEffort;
            super.onRecipeFinish();
            if (finished != null && version > 0) trainer.stampCards(version, effort);
        }
    }
}
