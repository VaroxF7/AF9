package com.ashfall.core.fab;

import com.ashfall.core.startup.RecipeLines;

import com.gregtechceu.gtceu.api.GTValues;

import net.minecraft.network.chat.Component;

/**
 * Adds the furnace temperature to the recipe viewer's pages of the thermal fab modes (the recipes carry it as GT's
 * "ebf_temp", like the blast furnace's), with the coil the Electric Blast Furnace needs and the smallest Arc
 * Furnace that reaches it.
 */
public final class FabRecipeInfo {

    /** Highest tier of the single-block furnace (the Arc Furnace). */
    private static final int MAX_SINGLE_TIER = GTValues.LuV;

    private FabRecipeInfo() {}

    public static void register() {
        for (String path : new String[] { "fab_calcination", "fab_cvd", "fab_crystal_growth" }) {
            RecipeLines.with(path, type -> {
                RecipeLines.add(type, data -> Component.translatable("ashfall.recipe.fab_temperature", data.getIntOr("ebf_temp", 0)));
                RecipeLines.add(type, data -> RecipeLines.coil(data.getIntOr("ebf_temp", 0)));
                RecipeLines.add(type, data -> {
                    int tier = singleTierFor(data.getIntOr("ebf_temp", 0));
                    return tier > MAX_SINGLE_TIER ? Component.translatable("ashfall.recipe.fab_multi_only") :
                            Component.translatable("ashfall.recipe.fab_single_tier", GTValues.VN[tier]);
                });
            });
        }
    }

    /** Lowest voltage tier whose single-block furnace reaches the temperature. */
    static int singleTierFor(int temperature) {
        int tier = GTValues.MV;
        while (tier <= MAX_SINGLE_TIER && FabThermal.temperatureOf(tier) < temperature) tier++;
        return tier;
    }
}
