package com.gregtechceu.gtceu.data.dynamic;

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
        return registries.lookupOrThrow((ResourceKey<? extends Registry<S>>) key);
    }

    @Override
    @SuppressWarnings({ "unchecked", "deprecation" })
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
        return registries.lookupOrThrow((ResourceKey<? extends Registry<S>>) key).listElements();
    }
}
