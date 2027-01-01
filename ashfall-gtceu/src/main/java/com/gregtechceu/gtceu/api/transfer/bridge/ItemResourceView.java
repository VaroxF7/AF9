package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.api.transfer.handler.IItemHandler;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.Objects;

/** Shows a transactional handler of another mod as an {@link IItemHandler}. Its stacks are copies. */
@SuppressWarnings("deprecation") // we have to join transactions of others, and have no other way to know them
record ItemResourceView(ResourceHandler<ItemResource> handler) implements IItemHandler {

    @Override
    public int getSlots() {
        return handler.size();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return handler.getResource(slot).toStack(handler.getAmountAsInt(slot));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int inserted = handler.insert(slot, ItemResource.of(stack), stack.getCount(), transaction);
            if (!simulate) transaction.commit();
            return stack.copyWithCount(stack.getCount() - inserted);
        }
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemResource resource = handler.getResource(slot);
        if (resource.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        amount = Math.min(amount, resource.getMaxStackSize());
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int extracted = handler.extract(slot, resource, amount, transaction);
            if (!simulate) transaction.commit();
            return resource.toStack(extracted);
        }
    }

    @Override
    public int getSlotLimit(int slot) {
        return handler.getCapacityAsInt(slot, ItemResource.EMPTY);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return !stack.isEmpty() && handler.isValid(slot, ItemResource.of(stack));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ItemResourceView view && view.handler == handler;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(handler);
    }
}
