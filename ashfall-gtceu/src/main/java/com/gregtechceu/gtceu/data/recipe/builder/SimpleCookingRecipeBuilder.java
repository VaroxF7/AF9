package com.gregtechceu.gtceu.data.recipe.builder;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.ItemStackTemplate;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import net.minecraft.core.component.predicates.DataComponentPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;

import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

@Accessors(chain = true, fluent = true)
public class SimpleCookingRecipeBuilder<T extends AbstractCookingRecipe> {

    private final AbstractCookingRecipe.Factory<T> constructor;
    protected final String folder;

    protected @Nullable Ingredient input;
    @Setter
    protected String group = "";
    @Setter
    protected CookingBookCategory category = CookingBookCategory.MISC;

    protected ItemStack output = ItemStack.EMPTY;
    @Setter
    protected float experience;
    @Setter
    protected int cookingTime;
    @Setter
    protected @Nullable Identifier id;

    protected SimpleCookingRecipeBuilder(@Nullable Identifier id, String folder,
                                         AbstractCookingRecipe.Factory<T> constructor) {
        this.id = id;
        this.folder = folder;
        this.constructor = constructor;
    }

    public static SimpleCookingRecipeBuilder<CampfireCookingRecipe> campfireCooking(@Nullable Identifier id) {
        return new SimpleCookingRecipeBuilder<>(id, "campfire_cooking", CampfireCookingRecipe::new);
    }

    public static SimpleCookingRecipeBuilder<SmeltingRecipe> smelting(@Nullable Identifier id) {
        return new SimpleCookingRecipeBuilder<>(id, "smelting", SmeltingRecipe::new);
    }

    public static SimpleCookingRecipeBuilder<BlastingRecipe> blasting(@Nullable Identifier id) {
        return new SimpleCookingRecipeBuilder<>(id, "blasting", BlastingRecipe::new);
    }

    public static SimpleCookingRecipeBuilder<SmokingRecipe> smoking(@Nullable Identifier id) {
        return new SimpleCookingRecipeBuilder<>(id, "smoking", SmokingRecipe::new);
    }

    public SimpleCookingRecipeBuilder<T> input(TagKey<Item> tag) {
        return input(GTIngredients.of(tag));
    }

    public SimpleCookingRecipeBuilder<T> input(TagKey<Item> tag, DataComponentPredicate components, boolean strict) {
        return input(DataComponentIngredient.of(strict, components, GTIngredients.itemTag(tag)));
    }

    public SimpleCookingRecipeBuilder<T> input(ItemStack itemStack) {
        if (!itemStack.getComponentsPatch().isEmpty()) {
            input = DataComponentIngredient.of(true, itemStack);
        } else {
            input = GTIngredients.of(itemStack);
        }
        return this;
    }

    public SimpleCookingRecipeBuilder<T> input(ItemLike itemLike) {
        return input(Ingredient.of(itemLike));
    }

    public SimpleCookingRecipeBuilder<T> input(Ingredient ingredient) {
        input = ingredient;
        return this;
    }

    public SimpleCookingRecipeBuilder<T> output(ItemStack itemStack) {
        this.output = itemStack.copy();
        return this;
    }

    public SimpleCookingRecipeBuilder<T> output(ItemStack itemStack, int count) {
        this.output = itemStack.copyWithCount(count);
        return this;
    }

    protected Identifier defaultId() {
        return BuiltInRegistries.ITEM.getKey(output.getItem());
    }

    private T create() {
        Objects.requireNonNull(input, "Input ingredient cannot be null");
        return constructor.create(new Recipe.CommonInfo(true),
                new AbstractCookingRecipe.CookingBookInfo(this.category, this.group),
                this.input, ItemStackTemplate.fromNonEmptyStack(this.output),
                this.experience, this.cookingTime);
    }

    public void save(RecipeOutput consumer) {
        consumer.accept(ResourceKey.create(Registries.RECIPE, id == null ? defaultId() : id.withPrefix(folder + "/")), create(), null);
    }
}
