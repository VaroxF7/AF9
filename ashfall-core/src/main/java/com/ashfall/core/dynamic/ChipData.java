package com.ashfall.core.dynamic;

import com.ashfall.core.common.StackData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * The NBT of an AI-designed circuit (docs/dynamic-recipes.md section 9): {@code ashfall_dyn} with the three values of the design:
 * the circuit tier, the token efficiency {@code tok} (permille, 1000 / (1 + b)) and the energy value {@code en} (permille,
 * 1000 / (1 + 0.25 b)), plus the score of the model that designed it and a fingerprint of the "tiny local AI". The tier is also in
 * the item id; nothing here picks a recipe.
 */
public final class ChipData {

    public static final String TAG = BlueprintData.TAG;
    public static final int VERSION = 1;

    private ChipData() {}

    /** Writes the design of a chip made by a model of {@code score} into {@code stack}. */
    public static void write(ItemStack stack, String tier, int score, long seed) {
        double b = DynMath.badness(score);
        CompoundTag t = new CompoundTag();
        t.putInt("v", VERSION);
        t.putString("tier", tier);
        t.putInt("s", score);
        t.putInt("tok", DynMath.chipTokenEfficiency(b));
        t.putInt("en", DynMath.chipEnergyValue(b));
        t.putLong("seed", seed);
        int[] layers = new int[8];
        for (int i = 0; i < layers.length; i++) layers[i] = (int) Math.floorMod(DynMath.mix(seed * 7 + i), 100L);
        t.putIntArray("layers", layers);
        StackData.put(stack, TAG, t);
    }

    public static CompoundTag of(ItemStack stack) {
        return StackData.get(stack, TAG);
    }

    public static boolean isDesigned(ItemStack stack) {
        return of(stack) != null;
    }

    /** Token efficiency of a chip in permille; 1000 (the baseline) for a chip without a design. */
    public static int tokenEfficiency(ItemStack stack) {
        CompoundTag t = of(stack);
        return t == null ? 1000 : Math.max(1, t.getIntOr("tok", 0));
    }

    /** Energy value of a chip in permille; 1000 for a chip without a design. */
    public static int energyValue(ItemStack stack) {
        CompoundTag t = of(stack);
        return t == null ? 1000 : Math.max(1, t.getIntOr("en", 0));
    }
}
