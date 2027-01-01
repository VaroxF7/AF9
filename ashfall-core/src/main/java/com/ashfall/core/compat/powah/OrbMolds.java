package com.ashfall.core.compat.powah;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;

import org.jspecify.annotations.Nullable;
import owmii.powah.block.energizing.EnergizingRecipe;
import owmii.powah.client.PowahClient;
import owmii.powah.recipe.Recipes;

import java.util.Collection;

/** The molds of the Energizing Orb Mk2: the items some energizing recipe keeps ({@code "nc": true}). */
public final class OrbMolds {

    private OrbMolds() {}

    /** Whether any recipe keeps the item. Few recipes do, so they are simply asked. */
    public static boolean isMold(@Nullable Level level, ItemStack stack) {
        if (level == null || stack.isEmpty()) return false;
        for (RecipeHolder<EnergizingRecipe> recipe : recipes(level)) {
            if (recipe.value().isCountedOrNonConsumed() && recipe.value().isMoldItem(stack)) return true;
        }
        return false;
    }

    private static Collection<RecipeHolder<EnergizingRecipe>> recipes(Level level) {
        if (level instanceof ServerLevel server) return server.recipeAccess().recipeMap().byType(Recipes.ENERGIZING.get());
        return Synced.recipes();
    }

    /** The client's list, which Powah receives from the server; a class of its own, so a server never loads it. */
    private static final class Synced {

        static Collection<RecipeHolder<EnergizingRecipe>> recipes() {
            return PowahClient.ENERGIZING_RECIPES;
        }
    }
}
