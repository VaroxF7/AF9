package com.ashfall.core.common;

import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/** What stands in a recipe's contents. */
public final class Contents {

    private Contents() {}

    /** An output that always comes. */
    public static Content sure(ItemStack stack) {
        return new Content(RecipeHelper.makeSizedIngredient(stack), ChanceLogic.getMaxChancedValue(), ChanceLogic.getMaxChancedValue());
    }

    public static Content sure(FluidStack stack) {
        return new Content(GTIngredients.sizedFluid(stack), ChanceLogic.getMaxChancedValue(), ChanceLogic.getMaxChancedValue());
    }

    /** The first item of an item content with its count, empty if it has none. */
    public static ItemStack item(Content content) {
        ItemStack[] stacks = items(content);
        return stacks.length == 0 ? ItemStack.EMPTY : stacks[0];
    }

    public static ItemStack[] items(Content content) {
        return GTIngredients.stacks(ItemRecipeCapability.CAP.of(content.content()));
    }

    /** The first fluid of a fluid content with its amount, empty if it has none. */
    public static FluidStack fluid(Content content) {
        FluidStack[] stacks = fluids(content);
        return stacks.length == 0 ? FluidStack.EMPTY : stacks[0];
    }

    public static FluidStack[] fluids(Content content) {
        return GTIngredients.stacks(FluidRecipeCapability.CAP.of(content.content()));
    }
}
