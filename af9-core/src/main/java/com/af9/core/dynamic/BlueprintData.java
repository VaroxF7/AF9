package com.af9.core.dynamic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * The NBT of a blueprint (docs/dynamic-recipes.md section 2.1): one compound {@code af9_dyn} on the stack. The item id says
 * the recipe family; GT's recipe lookup ignores NBT, so nothing here ever picks a recipe: machines read it.
 */
public final class BlueprintData {

    public static final String TAG = "af9_dyn";
    public static final int VERSION = 1;
    /** The recipe families (one item each): {@code af9:blueprint_<kind>}. */
    public static final List<String> KINDS = List.of("assembly", "chemical", "circuit", "smelting", "fluid");
    public static final int MIN_GRADE = 1, MAX_GRADE = 6;
    private static final String[] GRADE_NAMES = { "Draft", "Prototype", "Engineered", "Optimised", "Refined", "Perfected" };
    /** Where a blueprint can be found (chest roll): weights of grades 1 to 6 (docs 5.1). */
    public static final int[] CHEST_WEIGHTS = { 50, 30, 15, 5, 0, 0 };

    private BlueprintData() {}

    private static final String[] TIER_NAMES = { "ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV",
            "UIV", "UXV", "OpV", "MAX" };

    public static String tierName(int tier) {
        return TIER_NAMES[Math.max(0, Math.min(TIER_NAMES.length - 1, tier))];
    }

    public static String gradeName(int grade) {
        return GRADE_NAMES[Math.max(MIN_GRADE, Math.min(MAX_GRADE, grade)) - 1];
    }

    /** Start quality of a grade: 100, 180, 260, 340, 420, 500 plus a roll 0..80 taken from the seed. */
    public static int startQuality(int grade, long seed) {
        return 100 + 80 * (grade - 1) + (int) Math.floorMod(DynMath.mix(seed ^ 0x51ED270BL), 81L);
    }

    /** Minimum machine tier (GT tier index) of a grade: LV-MV, HV-EV, IV-LuV, ZPM-UV, UHV-UEV, UIV+; the seed picks within the band. */
    public static int tierFor(int grade, long seed) {
        return 1 + 2 * (grade - 1) + (int) Math.floorMod(DynMath.mix(seed ^ 0x7A11L), 2L);
    }

    /** Writes a fresh blueprint into {@code stack} (the stack's item must be the family item). */
    public static void create(ItemStack stack, String kind, int grade, long seed, String source) {
        CompoundTag t = new CompoundTag();
        int q0 = startQuality(grade, seed);
        t.putInt("v", VERSION);
        t.putString("kind", kind);
        t.putInt("grade", grade);
        t.putInt("q", q0);
        t.putInt("q0", q0);
        t.putInt("steps", 0);
        t.putLong("seed", seed);
        t.putIntArray("aff", new int[] { DynMath.affinity(seed, 0), DynMath.affinity(seed, 1),
                DynMath.affinity(seed, 2), DynMath.affinity(seed, 3) });
        t.putInt("tier", tierFor(grade, seed));
        t.putString("src", source);
        stack.getOrCreateTag().put(TAG, t);
    }

    /** The blueprint compound of a stack, or null (a blank blueprint, or not a blueprint). */
    public static CompoundTag of(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root != null && root.contains(TAG, 10) ? root.getCompound(TAG) : null;
    }

    public static boolean isResolved(ItemStack stack) {
        return of(stack) != null;
    }

    public static int grade(CompoundTag t) {
        return t.getInt("grade");
    }

    public static int quality(CompoundTag t) {
        return t.getInt("q");
    }

    public static int steps(CompoundTag t) {
        return t.getInt("steps");
    }

    public static int tier(CompoundTag t) {
        return t.getInt("tier");
    }

    public static long seed(CompoundTag t) {
        return t.getLong("seed");
    }

    public static String kind(CompoundTag t) {
        return t.getString("kind");
    }

    /** Hidden affinity i (0..3), 0..1000; a damaged tag gives the neutral 500. */
    public static int affinity(CompoundTag t, int i) {
        int[] a = t.getIntArray("aff");
        return a.length > i ? a[i] : 500;
    }

    /** Applies one Matrix improvement: the new quality and one more step. Used by the AI Matrix (a later PR). */
    public static void improve(CompoundTag t, int newQuality) {
        t.putInt("q", Math.max(quality(t), Math.min(1000, newQuality)));
        t.putInt("steps", steps(t) + 1);
    }

    /** A grade picked by weight from {@code roll} in [0, total). */
    public static int gradeFromRoll(int roll, int[] weights) {
        int acc = 0;
        for (int i = 0; i < weights.length; i++) {
            acc += weights[i];
            if (roll < acc) return i + 1;
        }
        return MIN_GRADE;
    }
}
