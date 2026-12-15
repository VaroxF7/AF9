package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The Cargo Loader's screen: 27 cargo slots, the fuel tank, the state of the pad and the rocket on it. */
public class CargoLoaderMenu extends AbstractContainerMenu {

    public static final int DATA_COUNT = 19;
    public static final int SLOTS_X = 8, SLOTS_Y = 104;
    public static final int PLAYER_Y = 170;
    /** The slot for a bucket of fuel, under the tank bar. */
    public static final int FUEL_X = 152, FUEL_Y = 86, FUEL_SLOT = CargoLoaderBlockEntity.SLOTS;

    private final ContainerData data;
    private final BlockPos pos;
    private final String padName;
    private final List<Entry> destinations;
    @Nullable
    private final GlobalPos target;
    private final ContainerLevelAccess access;

    /** A pad in the drop-down. */
    public record Entry(String name, GlobalPos pos) {}

    public CargoLoaderMenu(int id, Inventory playerInventory, IItemHandler items, IItemHandler fuelItem, ContainerData data, BlockPos pos, String padName,
                           List<Entry> destinations, @Nullable GlobalPos target, @Nullable CargoLoaderBlockEntity loader) {
        super(AdAstraLogistics.CARGO_LOADER_MENU.get(), id);
        this.data = data;
        this.pos = pos;
        this.padName = padName;
        this.destinations = destinations;
        this.target = target;
        this.access = loader == null || loader.getLevel() == null ? ContainerLevelAccess.NULL
                : ContainerLevelAccess.create(loader.getLevel(), pos);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new SlotItemHandler(items, row * 9 + col, SLOTS_X + col * 18, SLOTS_Y + row * 18));
        }
        addSlot(new SlotItemHandler(fuelItem, 0, FUEL_X, FUEL_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, 9 + row * 9 + col, 8 + col * 18, PLAYER_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 8 + col * 18, PLAYER_Y + 58));
        addDataSlots(data);
    }

    public static CargoLoaderMenu client(int id, Inventory playerInventory, FriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        String padName = buffer.readUtf(64);
        int count = buffer.readVarInt();
        List<Entry> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = buffer.readUtf(64);
            ResourceLocation dimension = buffer.readResourceLocation();
            list.add(new Entry(name, GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), buffer.readBlockPos())));
        }
        GlobalPos target = null;
        if (buffer.readBoolean()) {
            ResourceLocation dimension = buffer.readResourceLocation();
            target = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), buffer.readBlockPos());
        }
        return new CargoLoaderMenu(id, playerInventory, new ItemStackHandler(CargoLoaderBlockEntity.SLOTS), new ItemStackHandler(1), new SimpleContainerData(DATA_COUNT),
                pos, padName, list, target, null);
    }

    public BlockPos pos() {
        return pos;
    }

    /** The name of the pad the loader touches at the moment the screen opened. */
    public String padName() {
        return padName;
    }

    private int pair(int low) {
        return (data.get(low + 1) & 0xFFFF) << 16 | (data.get(low) & 0xFFFF);
    }

    public int tankAmount() {
        return pair(0);
    }

    public int tankCapacity() {
        return pair(2);
    }

    public int fluidId() {
        return data.get(4);
    }

    /** The pads the rocket can be sent to, as they were when the screen opened. */
    public List<Entry> destinations() {
        return destinations;
    }

    /** The destination picked when the screen opened (the screen keeps its own after that), or null. */
    @Nullable
    public GlobalPos initialTarget() {
        return target;
    }

    /** What the route check says now. */
    public CargoRoute.Status routeStatus() {
        return CargoRoute.Status.of(data.get(11));
    }

    /** The fuel the flight to the picked pad takes, in millibuckets (0 where it was not worked out). */
    public int routeCost() {
        return pair(12);
    }

    public CargoLoaderBlockEntity.Mode mode() {
        return CargoLoaderBlockEntity.Mode.of(data.get(14));
    }

    /** The registry id of the fluid in the fuel slot that is no fuel in this pack, -1 for none. */
    public int rejectedFluidId() {
        return data.get(18);
    }

    public int fuelPercent() {
        return data.get(15);
    }

    public int waitSeconds() {
        return pair(16);
    }

    public boolean hasPad() {
        return data.get(5) != 0;
    }

    /** {@link CargoLoaderBlockEntity#ROCKET_NONE}, READY or BUSY. */
    public int rocketState() {
        return data.get(6);
    }

    public int rocketFuel() {
        return pair(7);
    }

    public int rocketFuelCapacity() {
        return pair(9);
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, AdAstraLogistics.CARGO_LOADER.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int cargoEnd = CargoLoaderBlockEntity.SLOTS;
        int playerStart = cargoEnd + 1;
        if (index <= FUEL_SLOT) {
            if (!moveItemStackTo(stack, playerStart, slots.size(), true)) return ItemStack.EMPTY;
        } else if (FuelLoaderBlockEntity.holdsFluid(stack) && moveItemStackTo(stack, FUEL_SLOT, FUEL_SLOT + 1, false)) {
            // a bucket of fuel went into the fuel slot
        } else if (!moveItemStackTo(stack, 0, cargoEnd, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
