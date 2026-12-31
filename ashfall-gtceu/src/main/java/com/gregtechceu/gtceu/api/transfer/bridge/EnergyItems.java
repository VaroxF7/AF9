package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.api.transfer.handler.IEnergyStorage;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;

import org.jetbrains.annotations.Nullable;

/** The energy storages of items from other mods. */
public final class EnergyItems {

    private EnergyItems() {}

    /**
     * The energy storage of an item, which changes the stack itself. Changes that would turn it into another item are
     * not possible.
     */
    public static @Nullable IEnergyStorage get(ItemStack stack) {
        return stack.isEmpty() || open(stack) == null ? null : new Storage(stack);
    }

    private static @Nullable Opened open(ItemStack stack) {
        var slot = new ItemStacksResourceHandler(1);
        slot.set(0, ItemResource.of(stack), stack.getCount());
        var handler = ItemAccess.forHandlerIndexStrict(slot, 0).getCapability(Capabilities.Energy.ITEM);
        return handler == null ? null : new Opened(slot, EnergyStorageAdapter.unwrap(handler));
    }

    private record Opened(ItemStacksResourceHandler slot, IEnergyStorage storage) {}

    private record Storage(ItemStack stack) implements IEnergyStorage {

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            Opened opened = open(stack);
            if (opened == null) return 0;
            int received = opened.storage.receiveEnergy(amount, simulate);
            return simulate || write(opened.slot) ? received : 0;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            Opened opened = open(stack);
            if (opened == null) return 0;
            int extracted = opened.storage.extractEnergy(amount, simulate);
            return simulate || write(opened.slot) ? extracted : 0;
        }

        private boolean write(ItemStacksResourceHandler slot) {
            ItemStack changed = slot.getResource(0).toStack(slot.getAmountAsInt(0));
            if (!ItemStack.isSameItem(changed, stack) || changed.getCount() != stack.getCount()) return false;
            for (var entry : stack.getComponentsPatch().entrySet()) reset(entry.getKey());
            stack.applyComponents(changed.getComponentsPatch());
            return true;
        }

        private <T> void reset(DataComponentType<T> type) {
            stack.set(type, stack.getPrototype().get(type));
        }

        @Override
        public int getEnergyStored() {
            Opened opened = open(stack);
            return opened == null ? 0 : opened.storage.getEnergyStored();
        }

        @Override
        public int getMaxEnergyStored() {
            Opened opened = open(stack);
            return opened == null ? 0 : opened.storage.getMaxEnergyStored();
        }

        @Override
        public boolean canExtract() {
            Opened opened = open(stack);
            return opened != null && opened.storage.canExtract();
        }

        @Override
        public boolean canReceive() {
            Opened opened = open(stack);
            return opened != null && opened.storage.canReceive();
        }
    }
}
