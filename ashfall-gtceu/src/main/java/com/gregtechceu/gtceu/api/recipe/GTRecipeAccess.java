package com.gregtechceu.gtceu.api.recipe;

import com.gregtechceu.gtceu.api.recipe.lookup.RecipeManagerHandler;
import com.gregtechceu.gtceu.api.recipe.lookup.MapIngredientPool;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.ApiStatus;

import java.util.*;

/**
 * Finds recipes on both sides. The server owns the recipes, and clients only have the types which we ask the server to
 * send ({@link #syncedTypes()}).
 */
public final class GTRecipeAccess {

    private static volatile RecipeMap clientRecipes = RecipeMap.EMPTY;

    private GTRecipeAccess() {}

    public static <I extends RecipeInput,
            T extends Recipe<I>> Collection<RecipeHolder<T>> byType(Level level, RecipeType<T> type) {
        RecipeMap recipes = level instanceof ServerLevel serverLevel ? serverLevel.recipeAccess().recipeMap() :
                clientRecipes;
        return recipes.byType(type);
    }

    /** {@return every recipe type which clients need: our own ones, and those which our machines run too} */
    @ApiStatus.Internal
    public static Set<RecipeType<?>> syncedTypes() {
        Set<RecipeType<?>> types = new LinkedHashSet<>();
        for (RecipeType<?> type : BuiltInRegistries.RECIPE_TYPE) {
            if (type instanceof GTRecipeType gtRecipeType) {
                types.add(type);
                types.addAll(gtRecipeType.getProxyRecipes().keySet());
            }
        }
        types.add(GTRecipeTypes.EQUIPMENT_FOUNDRY_RECIPES.get());
        return types;
    }

    /**
     * @param recipes        what the server sent
     * @param sharesRecipes whether the server runs in this game, so that the recipe types are filled already
     */
    @ApiStatus.Internal
    public static void setClientRecipes(RecipeMap recipes, boolean sharesRecipes) {
        clientRecipes = recipes;
        if (sharesRecipes) return;
        fillRecipeTypes(recipes);
        for (RecipeType<?> type : BuiltInRegistries.RECIPE_TYPE) {
            if (!(type instanceof GTRecipeType recipeType)) continue;
            for (RecipeHolder<GTRecipe> holder : recipes.byType(recipeType)) {
                for (RecipeCondition<?> condition : holder.value().conditions) {
                    if (!(condition instanceof ResearchCondition research)) continue;
                    research.data.forEach(entry -> recipeType.addDataStickEntry(entry.researchId(), holder.value()));
                }
            }
        }
    }

    @ApiStatus.Internal
    public static void clearClientRecipes() {
        clientRecipes = RecipeMap.EMPTY;
    }

    /** Puts the recipes into the lookups and categories of our recipe types. */
    @ApiStatus.Internal
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static void fillRecipeTypes(RecipeMap recipes) {
        for (RecipeType<?> t : BuiltInRegistries.RECIPE_TYPE) {
            if (!(t instanceof GTRecipeType recipeType)) {
                continue;
            }
            recipeType.beginStagingRecipes();

            for (var entry : recipeType.getProxyRecipes().entrySet()) {
                Collection<RecipeHolder<?>> proxied = (Collection) recipes.byType((RecipeType) entry.getKey());
                if (proxied.isEmpty()) {
                    continue;
                }
                RecipeManagerHandler.addProxyRecipesToLookup(proxied, recipeType, entry.getKey(), entry.getValue());
            }

            RecipeManagerHandler.addRecipesToLookup(recipes.byType(recipeType), recipeType);
            recipeType.completeStagingRecipes();
        }
        MapIngredientPool.clear();
    }
}
