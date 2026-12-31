package com.gregtechceu.gtceu.api.transfer.bridge;

import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler.FluidAction;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandlerItem;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** The fluid handlers of items. */
public final class FluidItems {

    private static final Map<Item, Function<ItemStack, @Nullable IFluidHandlerItem>> HANDLERS = new IdentityHashMap<>();

    private FluidItems() {}

    /**
     * Gives items a fluid handler.
     *
     * @param factory makes the handler of a stack, or null if that stack has none. The handler changes the stack itself
     *                as far as that is possible, and {@link IFluidHandlerItem#getContainer()} is the result.
     */
    public static void register(RegisterCapabilitiesEvent event, Function<ItemStack, @Nullable IFluidHandlerItem> factory,
                                ItemLike... items) {
        for (ItemLike item : items) HANDLERS.put(item.asItem(), factory);
        event.registerItem(Capabilities.Fluid.ITEM, (stack, access) -> {
            if (stack.isEmpty() || factory.apply(stack.copyWithCount(1)) == null) return null;
            return new Adapter(access, factory);
        }, items);
    }

    /**
     * The fluid handler of an item. If the item is ours, then its handler changes the stack itself where that is
     * possible, so use {@link IFluidHandlerItem#getContainer()} for the result.
     */
    public static @Nullable IFluidHandlerItem get(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var factory = HANDLERS.get(stack.getItem());
        if (factory != null) return factory.apply(stack);

        var slot = new ItemStacksResourceHandler(1);
        slot.set(0, ItemResource.of(stack), stack.getCount());
        var handler = ItemAccess.forHandlerIndexStrict(slot, 0).getCapability(Capabilities.Fluid.ITEM);
        return handler == null ? null : new View(handler, slot);
    }

    private static final class View extends FluidResourceView implements IFluidHandlerItem {

        private final ItemStacksResourceHandler slot;

        private View(ResourceHandler<FluidResource> handler, ItemStacksResourceHandler slot) {
            super(handler);
            this.slot = slot;
        }

        @Override
        public ItemStack getContainer() {
            return slot.getResource(0).toStack(slot.getAmountAsInt(0));
        }
    }

    /**
     * Works on copies of what is in the {@link ItemAccess}, and exchanges it for the changed copy.
     */
    private record Adapter(ItemAccess access, Function<ItemStack, @Nullable IFluidHandlerItem> factory)
            implements ResourceHandler<FluidResource> {

        /** A handler for one of the items. */
        private @Nullable IFluidHandlerItem handler() {
            ItemResource resource = access.getResource();
            if (resource.isEmpty() || !HANDLERS.containsKey(resource.getItem())) return null;
            return factory.apply(resource.toStack());
        }

        @Override
        public int size() {
            var handler = handler();
            return handler == null ? 1 : handler.getTanks();
        }

        private FluidStack getStack(int index) {
            var handler = handler();
            return handler == null || index >= handler.getTanks() ? FluidStack.EMPTY : handler.getFluidInTank(index);
        }

        @Override
        public FluidResource getResource(int index) {
            return FluidResource.of(getStack(index));
        }

        @Override
        public long getAmountAsLong(int index) {
            return (long) getStack(index).getAmount() * access.getAmount();
        }

        @Override
        public long getCapacityAsLong(int index, FluidResource resource) {
            var handler = handler();
            return handler == null || index >= handler.getTanks() ? 0 :
                    (long) handler.getTankCapacity(index) * access.getAmount();
        }

        @Override
        public boolean isValid(int index, FluidResource resource) {
            var handler = handler();
            return handler != null && index < handler.getTanks() && handler.isFluidValid(index, resource.toStack(1));
        }

        @Override
        public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
            return insert(resource, amount, transaction);
        }

        @Override
        public int insert(FluidResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            return transfer(amount, transaction,
                    (handler, each) -> handler.fill(resource.toStack(each), FluidAction.EXECUTE));
        }

        @Override
        public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
            return resource.equals(getResource(index)) ? extract(resource, amount, transaction) : 0;
        }

        @Override
        public int extract(FluidResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            return transfer(amount, transaction,
                    (handler, each) -> handler.drain(resource.toStack(each), FluidAction.EXECUTE).getAmount());
        }

        private int transfer(int amount, TransactionContext transaction, Transfer transfer) {
            int count = access.getAmount();
            if (count == 0 || amount < count) return 0;
            // all items are changed in the same way
            var handler = handler();
            if (handler == null) return 0;
            int each = transfer.apply(handler, amount / count);
            if (each <= 0) return 0;
            ItemStack result = handler.getContainer();
            if (result.isEmpty()) {
                return each * access.extract(access.getResource(), count, transaction);
            }
            return each * access.exchange(ItemResource.of(result), count, transaction);
        }

        @FunctionalInterface
        private interface Transfer {

            int apply(IFluidHandlerItem handler, int amount);
        }

        @Override
        public boolean equals(Object o) {
            return o == this;
        }

        @Override
        public int hashCode() {
            return Objects.hash(access, factory);
        }
    }
}
