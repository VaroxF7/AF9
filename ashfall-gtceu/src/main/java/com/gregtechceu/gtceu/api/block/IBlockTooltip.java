package com.gregtechceu.gtceu.api.block;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A block that adds lines to the tooltip of its item, directly below the item's name.
 */
public interface IBlockTooltip {

    default void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                 TooltipFlag flag) {}
}
