package com.ashfall.core;

import com.ashfall.core.recipes.AshfallRecipes;
import com.ashfall.core.recipes.Removals;
import com.ashfall.core.registry.AshfallTagPrefixes;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.Map;

/**
 * Ashfall Core as a GregTech addon: GregTech finds this class by its annotation and asks it for recipes each time the
 * game loads its data.
 */
@GTAddon(AshfallCore.MOD_ID)
public class AshfallAddon implements IGTAddon {

    @Override
    public GTRegistrate getRegistrate() {
        return AshfallCore.REGISTRATE;
    }

    @Override
    public void addRecipes(RecipeOutput provider) {
        AshfallTagPrefixes.addRecipes(provider);
        AshfallRecipes.register(provider);
    }

    @Override
    public void editRecipes(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes, HolderLookup.Provider registries) {
        Removals.apply(recipes, registries);
    }
}
