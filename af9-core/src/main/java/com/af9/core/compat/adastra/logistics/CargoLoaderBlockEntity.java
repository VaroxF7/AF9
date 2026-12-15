package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Config;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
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
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Cargo Loader: put it against an Ad Astra launch pad and it is that pad's loading dock. What goes into its slots (by
 * hand, hopper, pipe or any item automation) is moved into the Cargo Rocket standing on the pad, and fuel that goes into its
 * tank (fluid pipes) is pumped into the rocket's tank. The first time it is next to a pad it enters it into the
 * {@link PadRegistry}, which is where cargo rockets look for places to fly to.
 */
public class CargoLoaderBlockEntity extends BlockEntity implements MenuProvider {

    public static final int SLOTS = 27;
    /** Screen states of the rocket. */
    public static final int ROCKET_NONE = 0, ROCKET_READY = 1, ROCKET_BUSY = 2;

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final FluidTank tank = new FluidTank(AF9Config.CARGO_LOADER_TANK.get(), stack -> FuelHelper.isFuel(stack.getFluid())) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };
    private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(() -> tank);
    private final LazyOptional<IItemHandler> itemCap = LazyOptional.of(() -> items);

    private int tickCounter;
    /** Where the pad is that the loader touches, or null (found again every second). */
    @Nullable
    private BlockPos pad;
    private int rocketState = ROCKET_NONE;
    private int rocketFuel;
    private int rocketFuelCapacity;

    public CargoLoaderBlockEntity(BlockPos pos, BlockState state) {
        super(AdAstraLogistics.CARGO_LOADER_TILE.get(), pos, state);
    }

    // ---- ticking ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, CargoLoaderBlockEntity loader) {
        if (level instanceof ServerLevel serverLevel) loader.tick(serverLevel);
    }

    private void tick(ServerLevel level) {
        tickCounter++;
        if (tickCounter % 20 == 1) {
            BlockPos found = LaunchPads.padNextTo(level, worldPosition);
            if (found != null && !found.equals(pad)) PadRegistry.get(level.getServer()).register(GlobalPos.of(level.dimension(), found));
            pad = found;
        }
        if (pad == null) {
            rocketState = ROCKET_NONE;
            return;
        }
        CargoRocket rocket = rocketOnPad(level);
        if (rocket == null) {
            rocketState = ROCKET_NONE;
            return;
        }
        rocketState = rocket.isIdle() ? ROCKET_READY : ROCKET_BUSY;
        rocketFuel = rocket.fuelAmount();
        rocketFuelCapacity = rocket.fuelCapacity();
        if (!rocket.isIdle()) return;
        // fuel: every few ticks, at the speed of the Fuel Loader
        if (tickCounter % 4 == 0 && !tank.isEmpty()) {
            FuelHelper.give(tank, new FuelHelper.Tank(rocket.fuelContainer(), rocket.fuelTag()), AF9Config.FUEL_LOADER_TRANSFER.get() * 4);
        }
        // cargo: once a second, up to the configured number of items
        if (tickCounter % 20 == 0) loadItems(rocket);
    }

    @Nullable
    private CargoRocket rocketOnPad(ServerLevel level) {
        List<CargoRocket> rockets = level.getEntitiesOfClass(CargoRocket.class, LaunchPads.above(pad));
        return rockets.isEmpty() ? null : rockets.get(0);
    }

    /** The rocket standing on this loader's pad, or null (the target of the loader's launch button). */
    @Nullable
    public CargoRocket rocket() {
        return level instanceof ServerLevel serverLevel && pad != null ? rocketOnPad(serverLevel) : null;
    }

    private void loadItems(CargoRocket rocket) {
        int budget = AF9Config.CARGO_LOADER_ITEMS.get();
        for (int slot = 0; slot < items.getSlots() && budget > 0; slot++) {
            ItemStack stack = items.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            int amount = Math.min(budget, stack.getCount());
            ItemStack offered = stack.copyWithCount(amount);
            ItemStack rest = rocket.insertCargo(offered);
            int moved = amount - rest.getCount();
            if (moved > 0) {
                stack.shrink(moved);
                items.setStackInSlot(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                budget -= moved;
            }
        }
    }

    // ---- what the screen shows ----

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
                    case 5 -> pad == null ? 0 : 1;
                    case 6 -> rocketState;
                    case 7 -> rocketFuel & 0xFFFF;
                    case 8 -> (rocketFuel >>> 16) & 0xFFFF;
                    case 9 -> rocketFuelCapacity & 0xFFFF;
                    case 10 -> (rocketFuelCapacity >>> 16) & 0xFFFF;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() {
                return CargoLoaderMenu.DATA_COUNT;
            }
        };
    }

    public ItemStackHandler items() {
        return items;
    }

    public FluidTank tank() {
        return tank;
    }

    @Nullable
    public BlockPos pad() {
        return pad;
    }

    /** The name of the pad in the registry (the screen's text box), "" when there is none. */
    public String padName() {
        if (!(level instanceof ServerLevel serverLevel) || pad == null) return "";
        String name = PadRegistry.get(serverLevel.getServer()).name(GlobalPos.of(serverLevel.dimension(), pad));
        return name == null ? "" : name;
    }

    /** What goes to the client when the screen opens. */
    public void writeOpenData(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(worldPosition);
        buffer.writeUtf(padName(), 64);
    }

    // ---- menu, capabilities, saving ----

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.af9.cargo_loader");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new CargoLoaderMenu(id, inventory, items, data(), worldPosition, padName(), this);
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
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        items.deserializeNBT(tag.getCompound("Items"));
        if (items.getSlots() != SLOTS) items.setSize(SLOTS);
        tank.readFromNBT(tag.getCompound("Tank"));
    }

    public void dropContents() {
        if (level == null) return;
        for (int i = 0; i < items.getSlots(); i++) {
            net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, items.getStackInSlot(i));
        }
    }
}
