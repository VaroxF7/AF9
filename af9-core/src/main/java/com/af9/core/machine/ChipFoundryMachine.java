package com.af9.core.machine;

import com.af9.core.dynamic.ChipData;
import com.af9.core.dynamic.DynMath;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;

import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The Advanced Circuit Manufacturer (docs/dynamic-recipes.md sections 9 to 11): besides the Pico recipes it designs AI circuits. A
 * recipe with the data key {@code af9_chip} (the tier, "uhv") is a design run: it needs a Quantum Computer in range
 * ({@link QuantumComputerMachine#find}) with a model of score at least {@link DynMath#APPROVED_SCORE}; then
 * <ul>
 * <li>every item and fluid input is scaled by {@link DynMath#chipMaterialFactor} of the model's badness (10x at the approval line,
 * the recipe's own amounts for a perfect model),</li>
 * <li>the run takes {@link DynMath#chipTimeFactor} times as long, stretched by the tokens the computer can give against the
 * {@link DynMath#chipTokenDemand} the design needs (50 tokens/s at best),</li>
 * <li>and the circuit that comes out carries its design ({@link ChipData}).</li>
 * </ul>
 * One design at a time: a parallel hatch makes a design run refuse to start.
 */
public class ChipFoundryMachine extends WorkableElectricMultiblockMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(ChipFoundryMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);

    public static final String DATA_KEY = "af9_chip";

    /** The score of the model of the design run in progress (0 for none). */
    @Persisted
    private int designScore;
    @Persisted
    private String designTier = "";

    public ChipFoundryMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    /** The design-run modifier: identity for every recipe without the {@code af9_chip} data key. */
    public static final RecipeModifier DESIGN = (machine, recipe) -> {
        if (!(machine instanceof ChipFoundryMachine foundry)) return ModifierFunction.IDENTITY;
        String tier = recipe.data == null ? "" : recipe.data.getString(DATA_KEY);
        if (tier.isEmpty()) return ModifierFunction.IDENTITY;
        for (var part : foundry.getParts()) {
            if (part instanceof ParallelHatchPartMachine parallel && parallel.getCurrentParallel() > 1) {
                return ModifierFunction.NULL;
            }
        }
        QuantumComputerMachine qc = QuantumComputerMachine.find(foundry);
        if (qc == null || qc.score() < DynMath.APPROVED_SCORE) return ModifierFunction.NULL;
        int score = qc.score();
        double b = DynMath.badness(score);
        double demand = DynMath.chipTokenDemand(b);
        double free = qc.freeTokens(foundry);
        if (free <= 0) return ModifierFunction.NULL;
        double fill = Math.min(1.0, free / demand);
        qc.reserve(foundry, Math.min(demand, free));
        foundry.designScore = score;
        foundry.designTier = tier;
        return ModifierFunction.builder()
                .inputModifier(ContentModifier.multiplier(DynMath.chipMaterialFactor(b)))
                .durationMultiplier(DynMath.chipTimeFactor(b) / fill)
                .build();
    };

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new FoundryRecipeLogic(this);
    }

    /** Writes the design into the circuits the run just put out (an {@code af9:ai_circuit_<tier>} without NBT). */
    void stampChips() {
        if (designScore <= 0 || designTier.isEmpty() || !(getLevel() instanceof ServerLevel level)) return;
        ResourceLocation id = new ResourceLocation("af9", "ai_circuit_" + designTier);
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.OUT, ItemRecipeCapability.CAP)) {
            if (!(handler instanceof NotifiableItemStackHandler items)) continue;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.storage.getStackInSlot(i);
                if (stack.isEmpty() || ChipData.isDesigned(stack) || !id.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                    continue;
                }
                ItemStack designed = stack.copy();
                long seed = DynMath.mix(level.getSeed() * 31 + getPos().asLong() * 31 + level.getGameTime() + i);
                ChipData.write(designed, designTier, designScore, seed);
                items.storage.setStackInSlot(i, designed);
            }
        }
        designScore = 0;
        designTier = "";
    }

    /** Recipe logic of the foundry: when a design run finishes, the circuits it made get their design. */
    public static class FoundryRecipeLogic extends RecipeLogic {

        protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
                FoundryRecipeLogic.class, RecipeLogic.MANAGED_FIELD_HOLDER);

        private final ChipFoundryMachine foundry;

        public FoundryRecipeLogic(ChipFoundryMachine foundry) {
            super(foundry);
            this.foundry = foundry;
        }

        @Override
        public ManagedFieldHolder getFieldHolder() {
            return MANAGED_FIELD_HOLDER;
        }

        @Override
        public void onRecipeFinish() {
            GTRecipe finished = lastRecipe;
            super.onRecipeFinish();
            if (finished != null && finished.data != null && !finished.data.getString(DATA_KEY).isEmpty()) {
                foundry.stampChips();
            }
        }
    }
}
