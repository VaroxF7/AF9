package com.ashfall.core.dynamic;

import com.ashfall.core.common.StackData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * The NBT of a trained model card (docs/dynamic-recipes.md section 2.5): one compound {@code ashfall_dyn} on the stack. The
 * AI Trainer writes it; the AI Matrix and the Quantum Computer read the score {@code s}. Nothing in it picks a recipe.
 */
public final class ModelData {

    public static final String TAG = BlueprintData.TAG;
    public static final int VERSION = 1;

    private ModelData() {}

    /** Writes a trained model into {@code stack}: version, effort, the score, a seed and the cosmetic layer fingerprint. */
    public static void write(ItemStack stack, int version, int effort, long seed, int steps) {
        CompoundTag t = new CompoundTag();
        int score = DynMath.score(version, effort);
        t.putInt("v", VERSION);
        t.putString("model", Long.toHexString(DynMath.mix(seed ^ 0xA11CE5L)));
        t.putInt("ver", version);
        t.putInt("eff", effort);
        t.putInt("s", score);
        t.putLong("seed", seed);
        int[] layers = new int[8];
        for (int i = 0; i < layers.length; i++) {
            layers[i] = (int) Math.floorMod(DynMath.mix(seed + i + score), 100L);
        }
        t.putIntArray("layers", layers);
        t.putInt("steps", steps);
        StackData.put(stack, TAG, t);
    }

    public static CompoundTag of(ItemStack stack) {
        return StackData.get(stack, TAG);
    }

    public static boolean isTrained(ItemStack stack) {
        return of(stack) != null;
    }

    /** The score S of a card, 0 for none. */
    public static int score(ItemStack stack) {
        CompoundTag t = of(stack);
        return t == null ? 0 : t.getIntOr("s", 0);
    }

    public static int version(CompoundTag t) {
        return t.getIntOr("ver", 0);
    }

    public static int effort(CompoundTag t) {
        return t.getIntOr("eff", 0);
    }
}
