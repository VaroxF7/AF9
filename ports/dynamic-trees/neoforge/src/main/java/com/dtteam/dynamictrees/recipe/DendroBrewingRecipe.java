package com.dtteam.dynamictrees.recipe;

import com.dtteam.dynamictrees.item.DendroPotion;
import net.minecraft.world.item.ItemStack;

/**
 * A brewing recipe definition for the {@link DendroPotion} item.
 *
 * @author Harley O'Connor
 */
public record DendroBrewingRecipe(ItemStack input, ItemStack ingredient, ItemStack output) {

	public boolean isInput(final ItemStack inputStack) {
		return ItemStack.isSameItemSameComponents(input, inputStack);
	}

	public boolean isIngredient(final ItemStack ingredientStack) {
		return ItemStack.isSameItemSameComponents(ingredient, ingredientStack);
	}

	public ItemStack getOutput(final ItemStack inputStack, final ItemStack ingredientStack) {
		if (!inputStack.isEmpty() && !ingredientStack.isEmpty() && isIngredient(ingredientStack) && isInput(inputStack)) {
			return this.output.copy();
		}
		return ItemStack.EMPTY;
	}

}
