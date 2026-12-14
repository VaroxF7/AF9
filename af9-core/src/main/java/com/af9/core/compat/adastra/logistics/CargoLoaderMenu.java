package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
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

/** The Cargo Loader's screen: 27 cargo slots, the fuel tank, the state of the pad and the rocket on it. */
public class CargoLoaderMenu extends AbstractContainerMenu {

    public static final int DATA_COUNT = 11;
    public static final int SLOTS_X = 8, SLOTS_Y = 92;
    public static final int PLAYER_Y = 158;

    private final ContainerData data;
    private final BlockPos pos;
    private final String padName;
    private final ContainerLevelAccess access;

    public CargoLoaderMenu(int id, Inventory playerInventory, IItemHandler items, ContainerData data, BlockPos pos, String padName,
                           @Nullable CargoLoaderBlockEntity loader) {
        super(AdAstraLogistics.CARGO_LOADER_MENU.get(), id);
        this.data = data;
        this.pos = pos;
        this.padName = padName;
        this.access = loader == null || loader.getLevel() == null ? ContainerLevelAccess.NULL
                : ContainerLevelAccess.create(loader.getLevel(), pos);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new SlotItemHandler(items, row * 9 + col, SLOTS_X + col * 18, SLOTS_Y + row * 18));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, 9 + row * 9 + col, 8 + col * 18, PLAYER_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 8 + col * 18, PLAYER_Y + 58));
        addDataSlots(data);
    }

    public static CargoLoaderMenu client(int id, Inventory playerInventory, FriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        return new CargoLoaderMenu(id, playerInventory, new ItemStackHandler(CargoLoaderBlockEntity.SLOTS), new SimpleContainerData(DATA_COUNT),
                pos, buffer.readUtf(64), null);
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
        if (index < cargoEnd) {
            if (!moveItemStackTo(stack, cargoEnd, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, cargoEnd, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
