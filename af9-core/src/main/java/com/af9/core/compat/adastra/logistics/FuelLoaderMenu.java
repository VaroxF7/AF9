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

/** The Fuel Loader's screen: the container to empty, the container to fill, the tank and the player's inventory. */
public class FuelLoaderMenu extends AbstractContainerMenu {

    public static final int DATA_COUNT = 6;
    public static final int SOURCE_X = 26, SOURCE_Y = 24, SINK_X = 26, SINK_Y = 54;

    private final ContainerData data;
    private final BlockPos pos;
    private final ContainerLevelAccess access;

    public FuelLoaderMenu(int id, Inventory playerInventory, IItemHandler items, ContainerData data, BlockPos pos,
                          @Nullable FuelLoaderBlockEntity loader) {
        super(AdAstraLogistics.FUEL_LOADER_MENU.get(), id);
        this.data = data;
        this.pos = pos;
        this.access = loader == null || loader.getLevel() == null ? ContainerLevelAccess.NULL
                : ContainerLevelAccess.create(loader.getLevel(), pos);
        addSlot(new SlotItemHandler(items, FuelLoaderBlockEntity.SLOT_SOURCE, SOURCE_X, SOURCE_Y));
        addSlot(new SlotItemHandler(items, FuelLoaderBlockEntity.SLOT_SINK, SINK_X, SINK_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, 9 + row * 9 + col, 8 + col * 18, 84 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        addDataSlots(data);
    }

    public static FuelLoaderMenu client(int id, Inventory playerInventory, FriendlyByteBuf buffer) {
        return new FuelLoaderMenu(id, playerInventory, new ItemStackHandler(2), new SimpleContainerData(DATA_COUNT), buffer.readBlockPos(), null);
    }

    public BlockPos pos() {
        return pos;
    }

    public int amount() {
        return (data.get(1) & 0xFFFF) << 16 | (data.get(0) & 0xFFFF);
    }

    public int capacity() {
        return (data.get(3) & 0xFFFF) << 16 | (data.get(2) & 0xFFFF);
    }

    /** The registry id of the fluid in the tank, -1 for none. */
    public int fluidId() {
        return data.get(4);
    }

    /** The registry id of the fluid in the source slot that is no fuel in this pack, -1 for none. */
    public int rejectedFluidId() {
        return data.get(5);
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, AdAstraLogistics.FUEL_LOADER.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < 2) {
            if (!moveItemStackTo(stack, 2, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, 2, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
