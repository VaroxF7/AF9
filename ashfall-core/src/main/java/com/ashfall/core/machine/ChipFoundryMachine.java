package com.ashfall.core.machine;

import com.ashfall.core.dynamic.ChipData;
import com.ashfall.core.dynamic.DynMath;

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
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;

import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * The Advanced Circuit Manufacturer (docs/dynamic-recipes.md sections 9 to 11): besides the Pico recipes it designs AI circuits. A
 * recipe with the data key {@code ashfall_chip} (the tier, "uhv") is a design run: it needs a Quantum Computer in range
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
public class ChipFoundryMachine extends AshfallMultiblock {

    public static final String DATA_KEY = "ashfall_chip";

    /** The score of the model of the design run in progress (0 for none). */
    @SaveField
    private int designScore;
    @SaveField
    private String designTier = "";

    public ChipFoundryMachine(BlockEntityCreationInfo holder) {
        super(holder, new FoundryRecipeLogic());
    }

    /** The design-run modifier: identity for every recipe without the {@code ashfall_chip} data key. */
    public static final RecipeModifier DESIGN = (machine, recipe) -> {
        if (!(machine instanceof ChipFoundryMachine foundry)) return ModifierFunction.IDENTITY;
        String tier = recipe.data == null ? "" : recipe.data.getStringOr(DATA_KEY, "");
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

    /** Writes the design into the circuits the run just put out (an {@code ashfall:ai_circuit_<tier>} without NBT). */
    void stampChips() {
        if (designScore <= 0 || designTier.isEmpty() || !(getLevel() instanceof ServerLevel level)) return;
        Identifier id = Identifier.fromNamespaceAndPath("ashfall", "ai_circuit_" + designTier);
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.OUT, ItemRecipeCapability.CAP)) {
            if (!(handler instanceof NotifiableItemStackHandler items)) continue;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.storage.getStackInSlot(i);
                if (stack.isEmpty() || ChipData.isDesigned(stack) || !id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    continue;
                }
                ItemStack designed = stack.copy();
                long seed = DynMath.mix(level.getSeed() * 31 + getBlockPos().asLong() * 31 + level.getGameTime() + i);
                ChipData.write(designed, designTier, designScore, seed);
                items.storage.setStackInSlot(i, designed);
            }
        }
        designScore = 0;
        designTier = "";
    }

    /** Recipe logic of the foundry: when a design run finishes, the circuits it made get their design. */
    public static class FoundryRecipeLogic extends RecipeLogic {



        @Override
        public void onRecipeFinish() {
            ChipFoundryMachine foundry = (ChipFoundryMachine) getRLMachine();
            GTRecipe finished = lastRecipe;
            super.onRecipeFinish();
            if (finished != null && finished.data != null && !finished.data.getStringOr(DATA_KEY, "").isEmpty()) {
                foundry.stampChips();
            }
        }
    }
}
