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

    /** When the loader sends the rocket by itself (the Launch button always works when the route is green). */
    public enum Mode {
        /** Only the Launch button (and picking a destination, when the config says so). */
        MANUAL,
        /** The hold is full: every slot has a full stack. */
        FULL,
        /** The tank is filled to a percentage. */
        FUEL,
        /** The rocket has been standing loaded on the pad for some time. */
        WAIT,
        /** A rising redstone signal. */
        REDSTONE;

        public static Mode of(int ordinal) {
            Mode[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : MANUAL;
        }

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    /** The slot a bucket or canister of fuel goes into: it empties into the tank. */
    private final ItemStackHandler fuelItem = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return FuelLoaderBlockEntity.holdsFluid(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private int rejectedFluid = -1;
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
    /** The destination picked in the screen (saved), and what the route check says about it. */
    @Nullable
    private GlobalPos target;
    private Mode mode = Mode.MANUAL;
    /** Fuel mode: percent of the tank (1 to 100). */
    private int fuelPercent = 100;
    /** Wait mode: seconds the loaded rocket stands before it goes. */
    private int waitSeconds = 60;
    /** Ticks the rocket has stood idle on the pad (not saved: counts again after a restart). */
    private int standing;
    private boolean wasPowered;
    private boolean pulse;
    private CargoRoute.Result route = new CargoRoute.Result(CargoRoute.Status.NO_PAD, 0);

    public CargoLoaderBlockEntity(BlockPos pos, BlockState state) {
        super(AdAstraLogistics.CARGO_LOADER_TILE.get(), pos, state);
    }

    // ---- ticking ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, CargoLoaderBlockEntity loader) {
        if (level instanceof ServerLevel serverLevel) loader.tick(serverLevel);
    }

    private void tick(ServerLevel level) {
        tickCounter++;
        emptyFuelItem();
        boolean powered = level.hasNeighborSignal(worldPosition);
        if (powered && !wasPowered) pulse = true;
        wasPowered = powered;
        if (tickCounter % 20 == 1) {
            BlockPos found = LaunchPads.padNextTo(level, worldPosition);
            if (found != null && !found.equals(pad)) PadRegistry.get(level.getServer()).register(GlobalPos.of(level.dimension(), found));
            pad = found;
        }
        if (pad == null) {
            rocketState = ROCKET_NONE;
            standing = 0;
            pulse = false;
            route = new CargoRoute.Result(CargoRoute.Status.NO_PAD, 0);
            return;
        }
        CargoRocket rocket = rocketOnPad(level);
        if (rocket == null) {
            rocketState = ROCKET_NONE;
            standing = 0;
            pulse = false;
            route = new CargoRoute.Result(CargoRoute.Status.NO_ROCKET, 0);
            return;
        }
        rocketState = rocket.isIdle() ? ROCKET_READY : ROCKET_BUSY;
        rocketFuel = rocket.fuelAmount();
        rocketFuelCapacity = rocket.fuelCapacity();
        if (tickCounter % 10 == 0 || rocketState == ROCKET_BUSY) route = check(level, rocket);
        if (!rocket.isIdle()) {
            standing = 0;
            pulse = false;
            return;
        }
        standing++;
        // fuel: every few ticks, at the speed of the Fuel Loader
        if (tickCounter % 4 == 0 && !tank.isEmpty()) {
            FuelHelper.give(tank, new FuelHelper.Tank(rocket.fuelContainer(), rocket.fuelTag()), AF9Config.FUEL_LOADER_TRANSFER.get() * 4);
        }
        // cargo: once a second, up to the configured number of items. A rocket that has just landed with a delivery is emptied
        // into the loader first, and is not loaded until it is empty.
        if (tickCounter % 20 == 0) {
            if (rocket.isDeliveryPending()) unloadDelivery(rocket);
            else loadItems(rocket);
            if (mode != Mode.MANUAL && triggered(rocket)) tryLaunch();
        }
        if (mode == Mode.REDSTONE && pulse) {
            pulse = false;
            tryLaunch();
        }
    }

    /** The container in the fuel slot empties into the tank, at the Fuel Loader's speed. */
    private void emptyFuelItem() {
        ItemStack source = fuelItem.getStackInSlot(0);
        rejectedFluid = !source.isEmpty() && !FuelLoaderBlockEntity.holdsFuel(source) ? FuelLoaderBlockEntity.firstFluidId(source) : -1;
        if (source.isEmpty() || tank.getSpace() <= 0) return;
        net.minecraftforge.fluids.capability.IFluidHandlerItem handler =
                source.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        if (handler == null) return;
        FluidStack wanted = handler.drain(Math.min(AF9Config.FUEL_LOADER_TRANSFER.get(), tank.getSpace()), IFluidHandler.FluidAction.SIMULATE);
        if (wanted.isEmpty() || !tank.isFluidValid(wanted)) return;
        int accepted = tank.fill(wanted, IFluidHandler.FluidAction.EXECUTE);
        if (accepted > 0) {
            handler.drain(new FluidStack(wanted, accepted), IFluidHandler.FluidAction.EXECUTE);
            fuelItem.setStackInSlot(0, handler.getContainer());
        }
    }

    /** Whether the loader's mode says the rocket goes now (the route is checked by {@link #tryLaunch}). */
    private boolean triggered(CargoRocket rocket) {
        if (rocket.isDeliveryPending() || target == null || !rocket.hasCargo()) return false;
        return switch (mode) {
            case FULL -> rocket.cargoFull();
            case FUEL -> rocket.fuelCapacity() > 0 && (long) rocket.fuelAmount() * 100 >= (long) fuelPercent * rocket.fuelCapacity();
            case WAIT -> standing >= waitSeconds * 20L;
            default -> false;
        };
    }

    public void setMode(int ordinal) {
        mode = Mode.of(ordinal);
        standing = 0;
        pulse = false;
        setChanged();
    }

    public void setValue(int value) {
        if (mode == Mode.FUEL) fuelPercent = Math.max(1, Math.min(100, value));
        else if (mode == Mode.WAIT) waitSeconds = Math.max(1, Math.min(360_000, value));
        setChanged();
    }

    /** Whether the rocket on the pad may fly to the picked pad, and what it costs. */
    private CargoRoute.Result check(ServerLevel level, CargoRocket rocket) {
        if (!rocket.isIdle()) return new CargoRoute.Result(CargoRoute.Status.ROCKET_BUSY, 0);
        boolean known = target != null && PadRegistry.get(level.getServer()).contains(target);
        return CargoRoute.evaluate(level.dimension(), pad, target, rocket.tier(), rocket.fuelAmount(), rocket.fuelCapacity(),
                rocket.efficientFuel(), known, known && CargoFlights.isBusy(level.getServer(), target, rocket.getUUID()));
    }

    private void unloadDelivery(CargoRocket rocket) {
        int budget = AF9Config.CARGO_LOADER_ITEMS.get();
        net.minecraft.world.Container hold = rocket.cargo();
        for (int slot = 0; slot < hold.getContainerSize() && budget > 0; slot++) {
            ItemStack stack = hold.getItem(slot);
            if (stack.isEmpty()) continue;
            int amount = Math.min(budget, stack.getCount());
            ItemStack rest = net.minecraftforge.items.ItemHandlerHelper.insertItem(items, stack.copyWithCount(amount), false);
            int moved = amount - rest.getCount();
            if (moved > 0) {
                stack.shrink(moved);
                hold.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                budget -= moved;
            }
        }
        if (rocket.cargo().isEmpty()) rocket.setDeliveryPending(false);
        hold.setChanged();
    }

    // ---- what the screen asks for ----

    /** The screen picked a destination: it has to be a pad in the registry; the loader launches when the flight is possible. */
    public void selectTarget(GlobalPos destination) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!PadRegistry.get(serverLevel.getServer()).contains(destination)) return;
        target = destination;
        setChanged();
        CargoRocket rocket = rocket();
        if (rocket != null) route = check(serverLevel, rocket);
        if (mode == Mode.MANUAL && AF9Config.CARGO_LAUNCH_ON_SELECT.get()) tryLaunch();
    }

    /** The Launch button (and a pick of a destination). Checks everything again and starts the countdown. */
    public void tryLaunch() {
        if (!(level instanceof ServerLevel serverLevel) || pad == null) return;
        CargoRocket rocket = rocketOnPad(serverLevel);
        if (rocket == null) return;
        route = check(serverLevel, rocket);
        if (route.ok() && target != null && rocket.startMission(target, route.cost())) {
            CargoFlights.reserve(serverLevel.getServer(), target, rocket.getUUID());
            rocketState = ROCKET_BUSY;
            route = new CargoRoute.Result(CargoRoute.Status.ROCKET_BUSY, 0);
        }
    }

    public void renamePad(String name) {
        if (!(level instanceof ServerLevel serverLevel) || pad == null) return;
        PadRegistry.get(serverLevel.getServer()).rename(GlobalPos.of(serverLevel.dimension(), pad), name);
    }

    /** The pads the rocket may be sent to (all the registered ones but this one), for the drop-down. */
    public List<PadRegistry.Pad> destinations() {
        if (!(level instanceof ServerLevel serverLevel)) return List.of();
        GlobalPos own = pad == null ? null : GlobalPos.of(serverLevel.dimension(), pad);
        return PadRegistry.get(serverLevel.getServer()).valid(serverLevel.getServer()).stream()
                .filter(entry -> !entry.pos().equals(own)).toList();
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
                    case 11 -> route.status().ordinal();
                    case 12 -> route.cost() & 0xFFFF;
                    case 13 -> (route.cost() >>> 16) & 0xFFFF;
                    case 14 -> mode.ordinal();
                    case 15 -> fuelPercent;
                    case 16 -> waitSeconds & 0xFFFF;
                    case 17 -> (waitSeconds >>> 16) & 0xFFFF;
                    case 18 -> rejectedFluid;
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

    public ItemStackHandler fuelItem() {
        return fuelItem;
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
        List<PadRegistry.Pad> list = destinations();
        buffer.writeVarInt(list.size());
        for (PadRegistry.Pad entry : list) {
            buffer.writeUtf(entry.name(), 64);
            buffer.writeResourceLocation(entry.pos().dimension().location());
            buffer.writeBlockPos(entry.pos().pos());
        }
        buffer.writeBoolean(target != null);
        if (target != null) {
            buffer.writeResourceLocation(target.dimension().location());
            buffer.writeBlockPos(target.pos());
        }
    }

    // ---- menu, capabilities, saving ----

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.af9.cargo_loader");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new CargoLoaderMenu(id, inventory, items, fuelItem, data(), worldPosition, padName(),
                destinations().stream().map(entry -> new CargoLoaderMenu.Entry(entry.name(), entry.pos())).toList(), target, this);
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
        tag.put("FuelItem", fuelItem.serializeNBT());
        tag.put("Tank", tank.writeToNBT(new CompoundTag()));
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("FuelPercent", fuelPercent);
        tag.putInt("WaitSeconds", waitSeconds);
        if (target != null) {
            tag.putString("TargetDimension", target.dimension().location().toString());
            tag.putLong("TargetPos", target.pos().asLong());
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        items.deserializeNBT(tag.getCompound("Items"));
        if (items.getSlots() != SLOTS) items.setSize(SLOTS);
        fuelItem.deserializeNBT(tag.getCompound("FuelItem"));
        tank.readFromNBT(tag.getCompound("Tank"));
        mode = Mode.of(tag.getInt("Mode"));
        fuelPercent = tag.contains("FuelPercent") ? Math.max(1, Math.min(100, tag.getInt("FuelPercent"))) : 100;
        waitSeconds = tag.contains("WaitSeconds") ? Math.max(1, Math.min(360_000, tag.getInt("WaitSeconds"))) : 60;
        target = null;
        if (tag.contains("TargetDimension")) {
            net.minecraft.resources.ResourceLocation dimension = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("TargetDimension"));
            if (dimension != null) {
                target = GlobalPos.of(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimension),
                        BlockPos.of(tag.getLong("TargetPos")));
            }
        }
    }

    public void dropContents() {
        if (level == null) return;
        for (int i = 0; i < items.getSlots(); i++) {
            net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, items.getStackInSlot(i));
        }
        net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5, fuelItem.getStackInSlot(0));
    }
}
