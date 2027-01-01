package com.gregtechceu.gtceu.api.addon;

import com.gregtechceu.gtceu.api.addon.events.MaterialCasingCollectionEvent;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.Map;
import java.util.function.Consumer;

@SuppressWarnings("unused")
public interface IGTAddon {

    /**
     * @return this addon's GTRegistrate instance.
     */
    GTRegistrate getRegistrate();

    default void addRecipes(RecipeOutput provider) {}

    default void removeRecipes(Consumer<Identifier> consumer) {}

    /**
     * Called once all recipes are there: those of data packs, GregTech's and every addon's. Entries can be taken out,
     * replaced and added; no further recipes are derived from them.
     *
     * @param recipes    every recipe of the game, by id
     * @param registries the registries to encode recipes with
     */
    default void editRecipes(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes, HolderLookup.Provider registries) {}

    /**
     * Register Material -> Casing block mappings here
     *
     * @deprecated Subscribe to the {@link MaterialCasingCollectionEvent} directly.
     */
    @Deprecated(forRemoval = true, since = "8.0.0")
    default void collectMaterialCasings(MaterialCasingCollectionEvent event) {}

    /**
     * @deprecated Subscribe to the {@link KJSRecipeKeyEvent} directly.
     */
    @Deprecated(forRemoval = true, since = "8.0.0")
    /**
     * Does this addon require high-tier content to be enabled?
     * 
     * @return if this addon requires highTier.
     */
    default boolean requiresHighTier() {
        return false;
    }
}
