package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.transfer.handler.IItemHandler;
import com.gregtechceu.gtceu.api.transfer.handler.IItemHandlerModifiable;
import com.gregtechceu.gtceu.api.transfer.handler.ItemHandlerHelper;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Shows an {@link IItemHandler} as a transactional handler.
 * <p>
 * What happens in a transaction is only simulated and remembered. It is carried out once the whole transaction is
 * committed, so that machines don't notice changes which are taken back again.
 */
public final class ItemHandlerAdapter extends SnapshotJournal<Int2ObjectMap<ItemHandlerAdapter.Change>>
                                      implements ResourceHandler<ItemResource>, IndexModifier<ItemResource> {

    // One adapter per handler, so that several users of a handler see each other's changes in a transaction.
    private static final Map<IItemHandler, ItemHandlerAdapter> ADAPTERS = new MapMaker()
            .weakKeys().weakValues().makeMap();

    private final IItemHandler handler;
    private Int2ObjectMap<Change> changes = Int2ObjectMaps.emptyMap();

    private ItemHandlerAdapter(IItemHandler handler) {
        this.handler = handler;
    }

    public static ItemHandlerAdapter of(IItemHandler handler) {
        return ADAPTERS.computeIfAbsent(handler, ItemHandlerAdapter::new);
    }

    /** The old kind of handler for a transactional one. */
    public static @Nullable IItemHandler unwrap(@Nullable ResourceHandler<ItemResource> handler) {
        if (handler == null) return null;
        return handler instanceof ItemHandlerAdapter adapter ? adapter.handler : new ItemResourceView(handler);
    }

    /**
     * What a transaction did to a slot so far.
     *
     * @param amount how much was put in, or, if negative, taken out
     */
    record Change(ItemResource resource, int amount) {}

    @Override
    public int size() {
        return handler.getSlots();
    }

    @Override
    public ItemResource getResource(int index) {
        Change change = changes.get(index);
        if (change != null) {
            return getAmountAsLong(index) == 0 ? ItemResource.EMPTY : change.resource;
        }
        return ItemResource.of(handler.getStackInSlot(index));
    }

    @Override
    public long getAmountAsLong(int index) {
        int amount = handler.getStackInSlot(index).getCount();
        Change change = changes.get(index);
        return change == null ? amount : Math.max(0, amount + change.amount);
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        int limit = handler.getSlotLimit(index);
        // slots with higher limits don't care about the size of stacks
        return resource.isEmpty() || limit > Item.ABSOLUTE_MAX_STACK_SIZE ? limit :
                Math.min(limit, resource.getMaxStackSize());
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return handler.isItemValid(index, resource.toStack());
    }

    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0) return 0;
        Change change = changes.get(index);
        if (change != null && !change.resource.equals(resource)) return 0;

        int before = change == null ? 0 : change.amount;
        int inserted;
        if (before < 0) {
            // what was taken out fits in again
            inserted = Math.min(amount, -before);
        } else {
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) before + amount);
            int remaining = handler.insertItem(index, resource.toStack(wanted), true).getCount();
            inserted = Math.max(0, wanted - remaining - before);
        }
        return change(index, resource, before, inserted, transaction);
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0) return 0;
        Change change = changes.get(index);
        if (change != null && !change.resource.equals(resource)) return 0;

        int before = change == null ? 0 : change.amount;
        int extracted;
        if (before > 0) {
            extracted = Math.min(amount, before);
        } else {
            if (!resource.matches(handler.getStackInSlot(index))) return 0;
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) amount - before);
            ItemStack stack = handler.extractItem(index, wanted, true);
            if (stack.isEmpty() || !resource.matches(stack)) return 0;
            extracted = Math.max(0, stack.getCount() + before);
        }
        return -change(index, resource, before, -extracted, transaction);
    }

    private int change(int index, ItemResource resource, int before, int difference, TransactionContext transaction) {
        if (difference == 0) return 0;
        updateSnapshots(transaction);
        var newChanges = new Int2ObjectOpenHashMap<>(changes);
        if (before + difference == 0) {
            newChanges.remove(index);
        } else {
            newChanges.put(index, new Change(resource, before + difference));
        }
        changes = newChanges;
        return difference;
    }

    @Override
    public void set(int index, ItemResource resource, int amount) {
        if (!(handler instanceof IItemHandlerModifiable modifiable)) {
            throw new UnsupportedOperationException(handler + " does not allow setting its contents");
        }
        modifiable.setStackInSlot(index, resource.toStack(amount));
    }

    @Override
    protected Int2ObjectMap<Change> createSnapshot() {
        return changes; // never modified, only replaced
    }

    @Override
    protected void revertToSnapshot(Int2ObjectMap<Change> snapshot) {
        changes = snapshot;
    }

    @Override
    protected void onRootCommit(Int2ObjectMap<Change> originalState) {
        var committed = changes;
        changes = Int2ObjectMaps.emptyMap();
        // take out first, that can only make room
        for (var entry : committed.int2ObjectEntrySet()) {
            int missing = -entry.getValue().amount;
            while (missing > 0) {
                int extracted = handler.extractItem(entry.getIntKey(), missing, false).getCount();
                if (extracted == 0) {
                    GTCEu.LOGGER.error("{} did not give {} {} which it had promised", handler, missing,
                            entry.getValue().resource);
                    break;
                }
                missing -= extracted;
            }
        }
        for (var entry : committed.int2ObjectEntrySet()) {
            Change change = entry.getValue();
            if (change.amount <= 0) continue;
            ItemStack rest = handler.insertItem(entry.getIntKey(), change.resource.toStack(change.amount), false);
            if (!rest.isEmpty()) rest = ItemHandlerHelper.insertItem(handler, rest, false);
            if (!rest.isEmpty()) {
                GTCEu.LOGGER.error("{} did not take {} which it had promised to", handler, rest);
            }
        }
    }

    @Override
    public String toString() {
        return "ItemHandlerAdapter[" + handler + "]";
    }
}
