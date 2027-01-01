package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Shows a transactional handler of another mod as an {@link IFluidHandler}. Its stacks are copies. */
@SuppressWarnings("deprecation") // see ItemResourceView
class FluidResourceView implements IFluidHandler {

    protected final ResourceHandler<FluidResource> handler;

    FluidResourceView(ResourceHandler<FluidResource> handler) {
        this.handler = handler;
    }

    @Override
    public int getTanks() {
        return handler.size();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return handler.getResource(tank).toStack(handler.getAmountAsInt(tank));
    }

    @Override
    public int getTankCapacity(int tank) {
        return handler.getCapacityAsInt(tank, handler.getResource(tank));
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return !stack.isEmpty() && handler.isValid(tank, FluidResource.of(stack));
    }

    @Override
    public int fill(FluidStack stack, FluidAction action) {
        if (stack.isEmpty()) return 0;
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int filled = handler.insert(FluidResource.of(stack), stack.getAmount(), transaction);
            if (action.execute()) transaction.commit();
            return filled;
        }
    }

    @Override
    public FluidStack drain(FluidStack stack, FluidAction action) {
        return stack.isEmpty() ? FluidStack.EMPTY : drain(FluidResource.of(stack), stack.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        if (maxDrain <= 0) return FluidStack.EMPTY;
        for (int i = 0; i < handler.size(); i++) {
            FluidResource resource = handler.getResource(i);
            if (resource.isEmpty()) continue;
            FluidStack drained = drain(resource, maxDrain, action);
            if (!drained.isEmpty()) return drained;
        }
        return FluidStack.EMPTY;
    }

    private FluidStack drain(FluidResource resource, int amount, FluidAction action) {
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int drained = handler.extract(resource, amount, transaction);
            if (action.execute()) transaction.commit();
            return resource.toStack(drained);
        }
    }

    @Override
    public boolean equals(Object o) {
        return o != null && o.getClass() == getClass() && ((FluidResourceView) o).handler == handler;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(handler);
    }
}
