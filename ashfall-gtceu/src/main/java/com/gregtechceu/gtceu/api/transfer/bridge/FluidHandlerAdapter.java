package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.transfer.fluid.IFluidHandlerModifiable;
import com.gregtechceu.gtceu.api.transfer.handler.FluidTank;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler.FluidAction;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import com.google.common.collect.MapMaker;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shows an {@link IFluidHandler} as a transactional handler, see {@link ItemHandlerAdapter}.
 * <p>
 * An {@link IFluidHandler} decides by itself which tank a fluid goes to, so what a transaction did is remembered for
 * each fluid and not for each tank.
 */
public final class FluidHandlerAdapter extends SnapshotJournal<Map<FluidResource, Integer>>
                                       implements ResourceHandler<FluidResource>, IndexModifier<FluidResource> {

    private static final Map<IFluidHandler, FluidHandlerAdapter> ADAPTERS = new MapMaker()
            .weakKeys().weakValues().makeMap();

    private final IFluidHandler handler;
    /** How much of each fluid was filled in, or, if negative, drained. */
    private Map<FluidResource, Integer> changes = Map.of();

    private FluidHandlerAdapter(IFluidHandler handler) {
        this.handler = handler;
    }

    public static FluidHandlerAdapter of(IFluidHandler handler) {
        return ADAPTERS.computeIfAbsent(handler, FluidHandlerAdapter::new);
    }

    /** The old kind of handler for a transactional one. */
    public static @Nullable IFluidHandler unwrap(@Nullable ResourceHandler<FluidResource> handler) {
        if (handler == null) return null;
        return handler instanceof FluidHandlerAdapter adapter ? adapter.handler : new FluidResourceView(handler);
    }

    /** The contents of a tank with the changes of the transaction applied, spread over the tanks from first to last. */
    private FluidStack getStack(int index) {
        FluidStack stack = handler.getFluidInTank(index);
        if (changes.isEmpty()) return stack;

        FluidStack[] stacks = new FluidStack[handler.getTanks()];
        for (int i = 0; i < stacks.length; i++) stacks[i] = handler.getFluidInTank(i).copy();
        for (var change : changes.entrySet()) {
            FluidResource resource = change.getKey();
            int amount = change.getValue();
            for (int i = 0; i < stacks.length && amount != 0; i++) {
                if (!resource.matches(stacks[i])) continue;
                int difference = amount < 0 ? -Math.min(-amount, stacks[i].getAmount()) :
                        Math.clamp(handler.getTankCapacity(i) - stacks[i].getAmount(), 0, amount);
                stacks[i].grow(difference);
                amount -= difference;
            }
            for (int i = 0; i < stacks.length && amount > 0; i++) {
                if (!stacks[i].isEmpty() || !handler.isFluidValid(i, resource.toStack(1))) continue;
                stacks[i] = resource.toStack(Math.min(amount, handler.getTankCapacity(i)));
                amount -= stacks[i].getAmount();
            }
        }
        return stacks[index];
    }

    @Override
    public int size() {
        return handler.getTanks();
    }

    @Override
    public FluidResource getResource(int index) {
        return FluidResource.of(getStack(index));
    }

    @Override
    public long getAmountAsLong(int index) {
        return getStack(index).getAmount();
    }

    @Override
    public long getCapacityAsLong(int index, FluidResource resource) {
        return handler.getTankCapacity(index);
    }

    @Override
    public boolean isValid(int index, FluidResource resource) {
        return handler.isFluidValid(index, resource.toStack(1));
    }

    @Override
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (size() > 1) {
            FluidStack stack = getStack(index);
            if (!stack.isEmpty() && !resource.matches(stack)) return 0;
            amount = Math.clamp(handler.getTankCapacity(index) - stack.getAmount(), 0, amount);
        }
        return insert(resource, amount, transaction);
    }

    @Override
    public int insert(FluidResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0) return 0;
        int before = changes.getOrDefault(resource, 0);
        int inserted;
        if (before < 0) {
            inserted = Math.min(amount, -before);
        } else {
            // the simulation doesn't know about other fluids which already took a tank
            if (before == 0 && !changes.isEmpty() && !hasTankFor(resource)) return 0;
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) before + amount);
            inserted = Math.max(0, handler.fill(resource.toStack(wanted), FluidAction.SIMULATE) - before);
        }
        return change(resource, before, inserted, transaction);
    }

    private boolean hasTankFor(FluidResource resource) {
        for (int i = 0; i < size(); i++) {
            FluidStack stack = getStack(i);
            if (stack.isEmpty() ? isValid(i, resource) : resource.matches(stack)) return true;
        }
        return false;
    }

    @Override
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        FluidStack stack = getStack(index);
        if (!resource.matches(stack)) return 0;
        return extract(resource, Math.min(amount, stack.getAmount()), transaction);
    }

    @Override
    public int extract(FluidResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0) return 0;
        int before = changes.getOrDefault(resource, 0);
        int extracted;
        if (before > 0) {
            extracted = Math.min(amount, before);
        } else {
            int wanted = (int) Math.min(Integer.MAX_VALUE, (long) amount - before);
            FluidStack drained = handler.drain(resource.toStack(wanted), FluidAction.SIMULATE);
            if (!resource.matches(drained)) return 0;
            extracted = Math.max(0, drained.getAmount() + before);
        }
        return -change(resource, before, -extracted, transaction);
    }

    private int change(FluidResource resource, int before, int difference, TransactionContext transaction) {
        if (difference == 0) return 0;
        updateSnapshots(transaction);
        var newChanges = new LinkedHashMap<>(changes);
        if (before + difference == 0) {
            newChanges.remove(resource);
        } else {
            newChanges.put(resource, before + difference);
        }
        changes = newChanges;
        return difference;
    }

    @Override
    public void set(int index, FluidResource resource, int amount) {
        switch (handler) {
            case IFluidHandlerModifiable modifiable -> modifiable.setFluidInTank(index, resource.toStack(amount));
            case FluidTank tank -> tank.setFluid(resource.toStack(amount));
            default -> {
                handler.drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
                if (!resource.isEmpty() && amount > 0) handler.fill(resource.toStack(amount), FluidAction.EXECUTE);
            }
        }
    }

    @Override
    protected Map<FluidResource, Integer> createSnapshot() {
        return changes; // never modified, only replaced
    }

    @Override
    protected void revertToSnapshot(Map<FluidResource, Integer> snapshot) {
        changes = snapshot;
    }

    @Override
    protected void onRootCommit(Map<FluidResource, Integer> originalState) {
        var committed = changes;
        changes = Map.of();
        committed.forEach((resource, amount) -> {
            if (amount >= 0) return;
            int drained = handler.drain(resource.toStack(-amount), FluidAction.EXECUTE).getAmount();
            if (drained != -amount) {
                GTCEu.LOGGER.error("{} gave {} of {} instead of {} as promised", handler, drained, resource, -amount);
            }
        });
        committed.forEach((resource, amount) -> {
            if (amount <= 0) return;
            int filled = handler.fill(resource.toStack(amount), FluidAction.EXECUTE);
            if (filled != amount) {
                GTCEu.LOGGER.error("{} took {} of {} instead of {} as promised", handler, filled, resource, amount);
            }
        });
    }

    @Override
    public String toString() {
        return "FluidHandlerAdapter[" + handler + "]";
    }
}
