package com.gregtechceu.gtceu.api.recipe.ingredient;

import net.minecraft.world.level.block.Block;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.DataComponentFluidIngredient;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/**
 * Makes ingredients, and lists what matches them. The game only tells which items an ingredient takes, but we also need
 * stacks with components, amounts, and a single example of each.
 */
public final class GTIngredients {

    private static final ItemStack[] NO_ITEMS = new ItemStack[0];
    private static final FluidStack[] NO_FLUIDS = new FluidStack[0];

    private GTIngredients() {}

    /** An ingredient that nothing matches, for tags without content. */
    private static final class NoTag {

        private static final HolderSet<Item> ITEMS = HolderSet.empty();
        private static final HolderSet<Fluid> FLUIDS = HolderSet.empty();
    }

    /** All items of a tag. Only works once tags are loaded, which is the case when recipes are made. */
    public static HolderSet<Item> itemTag(TagKey<Item> tag) {
        return BuiltInRegistries.ITEM.get(tag).<HolderSet<Item>>map(set -> set).orElse(NoTag.ITEMS);
    }

    /** All blocks of a tag. Only works once tags are loaded, which is the case when recipes are made. */
    public static HolderSet<Block> blockTag(TagKey<Block> tag) {
        return BuiltInRegistries.BLOCK.get(tag).<HolderSet<Block>>map(set -> set).orElseGet(HolderSet::empty);
    }

    /** All fluids of a tag. Only works once tags are loaded, which is the case when recipes are made. */
    public static HolderSet<Fluid> fluidTag(TagKey<Fluid> tag) {
        return BuiltInRegistries.FLUID.get(tag).<HolderSet<Fluid>>map(set -> set).orElse(NoTag.FLUIDS);
    }

    public static Ingredient of(TagKey<Item> tag) {
        HolderSet<Item> items = itemTag(tag);
        return items == NoTag.ITEMS ? empty() : Ingredient.of(items);
    }

    /** Matches the item of the stack, no matter its components. */
    public static Ingredient of(ItemStack stack) {
        return stack.isEmpty() ? empty() : Ingredient.of(stack.getItem());
    }

    /** Matches and shows the stack along with its components. */
    public static Ingredient exact(ItemStack stack) {
        return stack.isComponentsPatchEmpty() ? of(stack) : DataComponentIngredient.of(true, stack);
    }

    /** An ingredient which nothing matches. */
    public static Ingredient empty() {
        return new EmptyIngredient().toVanilla();
    }

    public static SizedIngredient sized(TagKey<Item> tag, int count) {
        return new SizedIngredient(of(tag), count);
    }

    public static FluidIngredient fluid(TagKey<Fluid> tag) {
        HolderSet<Fluid> fluids = fluidTag(tag);
        return fluids == NoTag.FLUIDS ? EmptyFluidIngredient.INSTANCE : FluidIngredient.of(fluids);
    }

    public static FluidIngredient emptyFluid() {
        return EmptyFluidIngredient.INSTANCE;
    }

    public static SizedFluidIngredient sizedFluid(TagKey<Fluid> tag, int amount) {
        return new SizedFluidIngredient(fluid(tag), amount);
    }

    public static SizedFluidIngredient sizedFluid(FluidStack stack) {
        return new SizedFluidIngredient(FluidIngredient.of(stack), stack.getAmount());
    }

    public static boolean isEmpty(Ingredient ingredient) {
        return ingredient.items().findAny().isEmpty();
    }

    public static boolean isEmpty(FluidIngredient ingredient) {
        return ingredient.fluids().isEmpty();
    }

    /** One stack of a single item for each item the ingredient takes. */
    public static ItemStack[] stacks(Ingredient ingredient) {
        return stacks(ingredient, 1);
    }

    /** One stack of the needed amount for each item the ingredient takes. */
    public static ItemStack[] stacks(SizedIngredient ingredient) {
        return stacks(ingredient.ingredient(), ingredient.count());
    }

    private static ItemStack[] stacks(Ingredient ingredient, int count) {
        if (ingredient.getCustomIngredient() instanceof StackIngredient custom) {
            return custom.stacks().map(stack -> stack.copyWithCount(count)).toArray(ItemStack[]::new);
        }
        if (ingredient.getCustomIngredient() instanceof DataComponentIngredient components) {
            return components.items().map(item -> new ItemStack(item, count, components.components()))
                    .toArray(ItemStack[]::new);
        }
        ItemStack[] stacks = ingredient.items().filter(item -> item.value() != Items.AIR)
                .map(item -> new ItemStack(item, count)).toArray(ItemStack[]::new);
        return stacks.length == 0 ? NO_ITEMS : stacks;
    }

    /** One bucket of each fluid the ingredient takes. */
    public static FluidStack[] stacks(FluidIngredient ingredient) {
        return stacks(ingredient, net.neoforged.neoforge.fluids.FluidInstance.BUCKET_VOLUME);
    }

    /** The needed amount of each fluid the ingredient takes. */
    public static FluidStack[] stacks(SizedFluidIngredient ingredient) {
        return stacks(ingredient.ingredient(), ingredient.amount());
    }

    private static FluidStack[] stacks(FluidIngredient ingredient, int amount) {
        if (ingredient instanceof DataComponentFluidIngredient components) {
            return components.fluids().stream()
                    .map(fluid -> new FluidStack(fluid, amount, components.components().asPatch()))
                    .toArray(FluidStack[]::new);
        }
        FluidStack[] stacks = ingredient.fluids().stream().map(fluid -> new FluidStack(fluid, amount))
                .toArray(FluidStack[]::new);
        return stacks.length == 0 ? NO_FLUIDS : stacks;
    }
}
