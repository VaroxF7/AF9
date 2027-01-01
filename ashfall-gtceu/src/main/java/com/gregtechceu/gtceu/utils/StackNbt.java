package com.gregtechceu.gtceu.utils;

import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Writes item and fluid stacks to raw tags and reads them back.
 */
public final class StackNbt {

    private StackNbt() {}

    /**
     * @return the stack as a tag, or an empty tag if the stack is empty
     */
    public static CompoundTag save(HolderLookup.Provider registries, ItemStack stack) {
        if (stack.isEmpty()) return new CompoundTag();
        return (CompoundTag) ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack)
                .getOrThrow();
    }

    /**
     * @return the stack, or nothing if the tag doesn't hold one that can be read (e.g. its item was removed)
     */
    public static Optional<ItemStack> parse(HolderLookup.Provider registries, CompoundTag tag) {
        if (tag.isEmpty()) return Optional.empty();
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result();
    }

    /**
     * Like {@link #parse}, but returns an empty stack instead of nothing.
     */
    public static ItemStack parseOrEmpty(HolderLookup.Provider registries, CompoundTag tag) {
        return parse(registries, tag).orElse(ItemStack.EMPTY);
    }

    public static CompoundTag save(HolderLookup.Provider registries, FluidStack stack) {
        if (stack.isEmpty()) return new CompoundTag();
        return (CompoundTag) FluidStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack)
                .getOrThrow();
    }

    public static FluidStack parseFluidOrEmpty(HolderLookup.Provider registries, CompoundTag tag) {
        if (tag.isEmpty()) return FluidStack.EMPTY;
        return FluidStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result()
                .orElse(FluidStack.EMPTY);
    }
}
