package com.ashfall.core.common;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import org.jetbrains.annotations.Nullable;

/**
 * Ashfall's own data on an item: named compounds in the stack's custom data. What is read is a copy, so a change only
 * counts once it is written back.
 */
public final class StackData {

    private StackData() {}

    /** The compound a stack carries under a key, or null. */
    public static @Nullable CompoundTag get(ItemStack stack, String key) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : data.copyTag().getCompound(key).orElse(null);
    }

    public static boolean has(ItemStack stack, String key) {
        return get(stack, key) != null;
    }

    /** Writes a value under a key; the stack's other custom data stays. */
    public static void put(ItemStack stack, String key, Tag value) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, root -> root.put(key, value));
    }

    public static void remove(ItemStack stack, String key) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, root -> root.remove(key));
    }
}
