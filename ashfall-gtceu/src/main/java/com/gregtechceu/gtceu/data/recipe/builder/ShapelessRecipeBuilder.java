package com.gregtechceu.gtceu.data.recipe.builder;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import java.util.Objects;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.data.recipes.RecipeBuilder;
import net.minecraft.world.item.ItemStackTemplate;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import net.minecraft.core.NonNullList;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;

import lombok.Setter;
import lombok.experimental.Accessors;

@Accessors(chain = true, fluent = true)
public class ShapelessRecipeBuilder {

    private final NonNullList<Ingredient> ingredients = NonNullList.create();
    @Setter
    protected String group = "";
    @Setter
    private CraftingBookCategory category = CraftingBookCategory.MISC;

    private ItemStack output = ItemStack.EMPTY;
    @Setter
    protected Identifier id;

    public ShapelessRecipeBuilder(Identifier id) {
        this.id = id;
    }

    public ShapelessRecipeBuilder requires(TagKey<Item> itemStack) {
        return requires(GTIngredients.of(itemStack));
    }

    public ShapelessRecipeBuilder requires(ItemStack itemStack) {
        if (!itemStack.getComponentsPatch().isEmpty()) {
            requires(DataComponentIngredient.of(true, itemStack));
        } else {
            requires(GTIngredients.of(itemStack));
        }
        return this;
    }

    public ShapelessRecipeBuilder requires(ItemLike itemLike) {
        return requires(Ingredient.of(itemLike));
    }

    public ShapelessRecipeBuilder requires(Ingredient ingredient) {
        ingredients.add(ingredient);
        return this;
    }

    public ShapelessRecipeBuilder output(ItemStack itemStack) {
        this.output = itemStack.copy();
        return this;
    }

    public ShapelessRecipeBuilder output(ItemStack itemStack, int count) {
        this.output = itemStack.copy();
        this.output.setCount(count);
        return this;
    }

    public ShapelessRecipe build() {
        return new ShapelessRecipe(RecipeBuilder.createCraftingCommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(this.category, Objects.requireNonNullElse(this.group, "")),
                ItemStackTemplate.fromNonEmptyStack(this.output), this.ingredients);
    }

    public void save(RecipeOutput consumer) {
        var recipeId = id;

        consumer.accept(ResourceKey.create(Registries.RECIPE, recipeId.withPrefix("shapeless/")), build(), null);
    }
}
