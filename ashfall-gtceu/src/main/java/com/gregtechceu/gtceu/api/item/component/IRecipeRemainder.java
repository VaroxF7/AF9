package com.gregtechceu.gtceu.api.item.component;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface IRecipeRemainder extends IItemComponent {

    ItemStack getRecipeRemained(ItemStack itemStack);

    /** What stays of an item after crafting, in the form that the game asks for. */
    @ApiStatus.Internal
    static @Nullable ItemStackTemplate getRemainder(IRecipeRemainder remainder, ItemInstance instance) {
        ItemStack stack = instance instanceof ItemStack itemStack ? itemStack.copy() :
                new ItemStack(instance.typeHolder(), instance.count(), instance instanceof ItemStackTemplate template ? template.components() : DataComponentPatch.EMPTY);
        ItemStack remained = remainder.getRecipeRemained(stack);
        return remained.isEmpty() ? null : ItemStackTemplate.fromNonEmptyStack(remained);
    }
}
