package com.tterrag.registrate.client;

import net.minecraft.world.item.ItemStack;

/** Computes the ARGB tint of one model layer of an item, or -1 for no tint. */
@FunctionalInterface
public interface ItemColor {

    int getColor(ItemStack stack, int tintIndex);
}
