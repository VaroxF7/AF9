package com.gregtechceu.gtceu.api.item.component;

import com.gregtechceu.gtceu.api.item.IDefaultComponents;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Enchantment;

public interface IEnchantableItem extends IDefaultComponents {

    /** How well it takes enchantments from an enchanting table, 0 to take none. */
    int getEnchantmentValue();

    boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment);

    @Override
    default void addDefaultComponents(Item item, DataComponentMap.Builder components,
                                      HolderLookup.Provider registries) {
        if (getEnchantmentValue() > 0) components.set(DataComponents.ENCHANTABLE, new Enchantable(getEnchantmentValue()));
    }
}
