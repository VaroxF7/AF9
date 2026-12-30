package com.blakebr0.mysticalagriculture.data.generator;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.data.recipe.ReprocessorRecipeBuilder;
import com.blakebr0.mysticalagriculture.registry.CropRegistry;
import net.minecraft.advancements.Advancement;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.crafting.Recipe;

public class RecipeJsonGenerator extends RecipeProvider {
    public RecipeJsonGenerator(BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
        super(recipes, advancements);
    }

    @Override
    protected void buildRecipes() {
        for (var crop : CropRegistry.getInstance().getCrops()) {
            var id = MysticalAgriculture.resource("seed/reprocessor/" + crop.getName());
            ReprocessorRecipeBuilder.seed(id, crop).save(this.output);
        }
    }
}
