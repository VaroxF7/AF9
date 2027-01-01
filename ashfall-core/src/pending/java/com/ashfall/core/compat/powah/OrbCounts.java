package com.ashfall.core.compat.powah;

/**
 * What an Energizing Orb recipe of Powah carries on top of its own data: how many of each ingredient it takes (a recipe's
 * ingredient may say {@code "count": 4}) and which ingredients stay in the orb (a recipe's ingredient may say
 * {@code "nc": true}: a mold the craft shapes with but does not use up). Mixed into Powah's recipe class
 * ({@code OrbRecipeMixin}); the counts run in step with the recipe's ingredient list, an empty array is "one of
 * each" (Powah's own recipes).
 */
public interface OrbCounts {

    int[] ashfallCounts();

    void ashfallSetCounts(int[] counts);

    boolean[] ashfallNc();

    void ashfallSetNc(boolean[] nc);

    /**
     * A recipe with an ingredient of more than one, or one the craft keeps (a mold): it runs in the Energizing Orb
     * Mk2 only.
     */
    boolean ashfallCounted();
}
