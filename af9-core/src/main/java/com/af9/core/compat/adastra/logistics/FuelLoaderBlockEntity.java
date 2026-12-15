package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Config;

import net.minecraft.world.entity.Entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.ItemStackHandler;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Fuel Loader: takes fuel (a fluid of an Ad Astra fuel tag) from fluid containers in its two slots or from pipes, and
 * gives it to the Ad Astra rockets and rovers inside its working area. Ported from the Ad Astra: Giselle Addon's
 * {@code FuelLoaderBlockEntity} (MIT, Copyright (c) 2021 gisellevonbingen); it is built on Forge's fluid and item
 * capabilities here instead of Ad Astra's machine classes, so GregTech's pipes connect to it from every side.
 */
public class FuelLoaderBlockEntity extends BlockEntity implements MenuProvider, WorkingArea {

    public static final int SLOT_SOURCE = 0;
    public static final int SLOT_SINK = 1;
    private static final String KEY_VISIBLE = "workingAreaVisible";

    private final ItemStackHandler items = new ItemStackHandler(2) {
        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            if (slot == SLOT_SINK) return stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent();
            // any container with a fluid in it: one that is not a fuel is told so on the screen, not just refused
            return holdsFluid(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final FluidTank tank = new FluidTank(AF9Config.FUEL_LOADER_CAPACITY.get(), stack -> FuelHelper.isFuel(stack.getFluid())) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };
    private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(() -> tank);
    private final LazyOptional<net.minecraftforge.items.IItemHandler> itemCap = LazyOptional.of(() -> items);
    private boolean workingAreaVisible;
    /** The fluid in the source slot that is no fuel here (shown on the screen), -1 for none. */
    private int rejectedFluid = -1;

    public FuelLoaderBlockEntity(BlockPos pos, BlockState state) {
        super(AdAstraLogistics.FUEL_LOADER_TILE.get(), pos, state);
    }

    // ---- what the screen shows: the fluid in the tank, as shorts (a data slot is sent as a short) ----

    public ContainerData data() {
        return new ContainerData() {
            @Override
            public int get(int index) {
                FluidStack fluid = tank.getFluid();
                return switch (index) {
                    case 0 -> fluid.getAmount() & 0xFFFF;
                    case 1 -> (fluid.getAmount() >>> 16) & 0xFFFF;
                    case 2 -> tank.getCapacity() & 0xFFFF;
                    case 3 -> (tank.getCapacity() >>> 16) & 0xFFFF;
                    case 4 -> fluid.isEmpty() ? -1 : BuiltInRegistries.FLUID.getId(fluid.getFluid());
                    case 5 -> rejectedFluid;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() {
                return FuelLoaderMenu.DATA_COUNT;
            }
        };
    }

    public ItemStackHandler items() {
        return items;
    }

    public FluidTank tank() {
        return tank;
    }

    // ---- ticking ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, FuelLoaderBlockEntity loader) {
        if (level.isClientSide()) return;
        loader.processTank();
        loader.fuelVehiclesAround();
    }

    /** Whether the item is a container (bucket, canister) with any fluid in it. */
    public static boolean holdsFluid(ItemStack stack) {
        IFluidHandlerItem handler = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        if (handler == null) return false;
        for (int i = 0; i < handler.getTanks(); i++) {
            if (!handler.getFluidInTank(i).isEmpty()) return true;
        }
        return false;
    }

    /** The registry id of the first fluid in the container, -1 for none. */
    public static int firstFluidId(ItemStack stack) {
        IFluidHandlerItem handler = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        if (handler == null) return -1;
        for (int i = 0; i < handler.getTanks(); i++) {
            FluidStack fluid = handler.getFluidInTank(i);
            if (!fluid.isEmpty()) return BuiltInRegistries.FLUID.getId(fluid.getFluid());
        }
        return -1;
    }

    /** Whether the item is a container (bucket, canister) with a fuel in it. */
    public static boolean holdsFuel(ItemStack stack) {
        IFluidHandlerItem handler = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        if (handler == null) return false;
        for (int i = 0; i < handler.getTanks(); i++) {
            FluidStack fluid = handler.getFluidInTank(i);
            if (!fluid.isEmpty() && FuelHelper.isFuel(fluid.getFluid())) return true;
        }
        return false;
    }

    /** The source slot's container empties into the tank, the sink slot's container is filled from it. */
    private void processTank() {
        int rate = AF9Config.FUEL_LOADER_TRANSFER.get();
        ItemStack source = items.getStackInSlot(SLOT_SOURCE);
        rejectedFluid = !source.isEmpty() && !holdsFuel(source) ? firstFluidId(source) : -1;
        if (!source.isEmpty() && tank.getSpace() > 0) {
            IFluidHandlerItem handler = source.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
            if (handler != null) {
                FluidStack wanted = handler.drain(Math.min(rate, tank.getSpace()), IFluidHandler.FluidAction.SIMULATE);
                if (!wanted.isEmpty() && tank.isFluidValid(wanted)) {
                    int accepted = tank.fill(wanted, IFluidHandler.FluidAction.EXECUTE);
                    if (accepted > 0) {
                        handler.drain(new FluidStack(wanted, accepted), IFluidHandler.FluidAction.EXECUTE);
                        items.setStackInSlot(SLOT_SOURCE, handler.getContainer());
                    }
                }
            }
        }
        ItemStack sink = items.getStackInSlot(SLOT_SINK);
        if (!sink.isEmpty() && !tank.isEmpty()) {
            IFluidHandlerItem handler = sink.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
            if (handler != null) {
                FluidStack offer = new FluidStack(tank.getFluid(), Math.min(rate, tank.getFluidAmount()));
                int accepted = handler.fill(offer, IFluidHandler.FluidAction.EXECUTE);
                if (accepted > 0) {
                    tank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
                    items.setStackInSlot(SLOT_SINK, handler.getContainer());
                }
            }
        }
    }

    private void fuelVehiclesAround() {
        if (tank.isEmpty() || level == null) return;
        List<Entity> vehicles = new java.util.ArrayList<>(
                level.getEntitiesOfClass(Entity.class, getWorkingArea(), entity -> FuelHelper.tankOf(entity) != null));
        // a launch pad the loader touches: the vehicle on it is fuelled wherever it stands (the Cargo Rocket is big, and its
        // pad is bigger than the working range)
        BlockPos pad = LaunchPads.padNextTo(level, worldPosition);
        if (pad != null) {
            for (Entity vehicle : level.getEntitiesOfClass(Entity.class, LaunchPads.above(pad), entity -> FuelHelper.tankOf(entity) != null)) {
                if (!vehicles.contains(vehicle)) vehicles.add(vehicle);
            }
        }
        for (Entity vehicle : vehicles) {
            if (tank.isEmpty()) return;
            giveFuel(vehicle);
        }
    }

    /** Fills the vehicle's tank from the loader's, at most {@code fuelLoaderTransfer} millibuckets per tick. */
    private void giveFuel(Entity vehicle) {
        FuelHelper.Tank target = FuelHelper.tankOf(vehicle);
        if (target == null) return;
        FuelHelper.give(tank, target, AF9Config.FUEL_LOADER_TRANSFER.get());
    }

    // ---- the working area ----

    @Override
    public boolean isWorkingAreaVisible() {
        return workingAreaVisible;
    }

    @Override
    public void setWorkingAreaVisible(boolean visible) {
        if (workingAreaVisible == visible) return;
        workingAreaVisible = visible;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public AABB getWorkingArea() {
        return getWorkingArea(worldPosition);
    }

    @Override
    public AABB getWorkingArea(BlockPos pos) {
        return WorkingArea.boxOf(pos, AF9Config.FUEL_LOADER_RANGE.get());
    }

    @Override
    public AABB getRenderBoundingBox() {
        return getWorkingArea().inflate(1);
    }

    // ---- menu, capabilities, saving ----

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.af9.fuel_loader");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new FuelLoaderMenu(id, inventory, items, data(), worldPosition, this);
    }

    @NotNull
    @Override
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.FLUID_HANDLER) return fluidCap.cast();
        if (cap == ForgeCapabilities.ITEM_HANDLER) return itemCap.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        fluidCap.invalidate();
        itemCap.invalidate();
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        tag.put("Tank", tank.writeToNBT(new CompoundTag()));
        tag.putBoolean(KEY_VISIBLE, workingAreaVisible);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        items.deserializeNBT(tag.getCompound("Items"));
        // a saved size from before a change of the slots would not fit
        if (items.getSlots() != 2) items.setSize(2);
        tank.readFromNBT(tag.getCompound("Tank"));
        workingAreaVisible = tag.getBoolean(KEY_VISIBLE);
    }

    @NotNull
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putBoolean(KEY_VISIBLE, workingAreaVisible);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Drops what is in the slots when the block is broken. */
    public void dropContents() {
        if (level == null) return;
        for (int i = 0; i < items.getSlots(); i++) {
            net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, items.getStackInSlot(i));
        }
    }

    /** The server level, where the loader is (for the packet check). */
    @Nullable
    public ServerLevel serverLevel() {
        return level instanceof ServerLevel serverLevel ? serverLevel : null;
    }
}
