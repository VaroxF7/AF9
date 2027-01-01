package brachy.modularui.value.sync;

import brachy.modularui.widgets.slot.ModularSlot;

import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;

import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;

import java.util.function.*;

public class SyncHandlers {

    private SyncHandlers() {}

    public static IntSyncValue intNumber(IntSupplier getter, IntConsumer setter) {
        return new IntSyncValue(getter, setter);
    }

    public static LongSyncValue longNumber(LongSupplier getter, LongConsumer setter) {
        return new LongSyncValue(getter, setter);
    }

    public static BooleanSyncValue bool(BooleanSupplier getter, BooleanConsumer setter) {
        return new BooleanSyncValue(getter, setter);
    }

    public static DoubleSyncValue doubleNumber(DoubleSupplier getter, DoubleConsumer setter) {
        return new DoubleSyncValue(getter, setter);
    }

    public static StringSyncValue string(Supplier<String> getter, Consumer<String> setter) {
        return new StringSyncValue(getter, setter);
    }

    public static <H extends ResourceHandler<ItemResource> & IndexModifier<ItemResource>> ModularSlot itemSlot(H inventory, int index) {
        return new ModularSlot(inventory, index);
    }

    public static ModularSlot itemSlot(ItemStacksResourceHandler inventory, int index) {
        return new ModularSlot(inventory, index);
    }

    public static ModularSlot itemSlot(ResourceHandler<ItemResource> inventory, IndexModifier<ItemResource> modifier,
                                       int index) {
        return new ModularSlot(inventory, modifier, index);
    }

    public static FluidSlotSyncHandler fluidSlot(ResourceHandler<FluidResource> fluidTank) {
        return new FluidSlotSyncHandler(fluidTank);
    }

    public static FluidSlotSyncHandler fluidSlot(ResourceHandler<FluidResource> fluidHandler, int tankIndex) {
        return new FluidSlotSyncHandler(fluidHandler, tankIndex);
    }

    public static <T extends Enum<T>> EnumSyncValue<T> enumValue(Class<T> clazz, Supplier<T> getter,
                                                                 Consumer<T> setter) {
        return new EnumSyncValue<>(clazz, getter, setter);
    }

    public static <B extends ByteBuf, T> GenericSyncValue.Builder<B, T> generic(Class<T> type) {
        return GenericSyncValue.builder(type);
    }
}
