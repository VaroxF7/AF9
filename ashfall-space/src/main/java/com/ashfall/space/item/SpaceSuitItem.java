package com.ashfall.space.item;

import java.util.function.Consumer;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The chest piece, which carries the air bottles. */
public class SpaceSuitItem extends Item {
    public SpaceSuitItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(OxygenCanisterItem.airLine(SpaceSuit.air(stack), SpaceSuit.CAPACITY));
    }
}
