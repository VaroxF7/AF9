package com.gregtechceu.gtceu.data.dynamic;

import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.data.recipes.RecipeBuilder;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceKey;

import java.util.stream.Stream;

/** A recipe output which looks things up in loaded registries. */
public abstract class DynamicRecipeOutput implements RecipeOutput {

    private final HolderLookup.Provider registries;

    /** Our recipes are not in the recipe registry, but their unlock advancements refer to them. */
    private final HolderGetter<Recipe<?>> recipes = UnloadedRegistryLookup.of(Registries.RECIPE);

    protected DynamicRecipeOutput(HolderLookup.Provider registries) {
        this.registries = registries;
    }

    @SuppressWarnings("removal")
    @Override
    public Advancement.Builder advancement() {
        return Advancement.Builder.recipeAdvancement().parent(RecipeBuilder.ROOT_RECIPE_ADVANCEMENT);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
        if (key.equals(Registries.RECIPE)) return (HolderGetter<S>) recipes;
        return registries.lookupOrThrow((ResourceKey<? extends Registry<S>>) key);
    }

    @Override
    @SuppressWarnings({ "unchecked", "deprecation" })
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
        return registries.lookupOrThrow((ResourceKey<? extends Registry<S>>) key).listElements();
    }
}
