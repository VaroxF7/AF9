package com.gregtechceu.gtceu.api.recipe.ingredient;

import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;

import java.util.stream.Stream;

/** An ingredient which can show the exact stacks it takes, along with their components. */
public interface StackIngredient extends ICustomIngredient {

    Stream<ItemStack> stacks();

    @Override
    default Stream<Holder<Item>> items() {
        return stacks().filter(stack -> !stack.isEmpty()).map(ItemStack::typeHolder).distinct();
    }
}
