package com.gregtechceu.gtceu.api.item.component;

import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbility;

public interface IAbilityItem extends IItemComponent {

    default boolean canPerformAction(ItemInstance stack, ItemAbility action) {
        return false;
    }
}
