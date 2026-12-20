package com.af9.core.compat.adastra.logistics;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The Cargo Rocket's hold: a chest of six rows, and the rocket's fuel level shown beside it. */
public class CargoRocketMenu extends AbstractContainerMenu {

    public static final int ROWS = 6;
    public static final int DATA_COUNT = 5;

    private final Container hold;
    private final ContainerData data;

    public CargoRocketMenu(int id, Inventory playerInventory, Container hold, ContainerData data) {
        super(AdAstraLogistics.CARGO_ROCKET_MENU.get(), id);
        this.hold = hold;
        this.data = data;
        hold.startOpen(playerInventory.player);
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(hold, col + row * 9, 8 + col * 18, 18 + row * 18));
        }
        int offset = (ROWS - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 8 + col * 18, 161 + offset));
        addDataSlots(data);
    }

    /** The client's menu: the hold and the numbers are filled in from the server. */
    public static CargoRocketMenu client(int id, Inventory playerInventory, FriendlyByteBuf buffer) {
        return new CargoRocketMenu(id, playerInventory, new SimpleContainer(CargoRocket.CARGO_SLOTS), new SimpleContainerData(DATA_COUNT));
    }

    /** The data of a rocket for the server's menu. */
    public static ContainerData dataOf(CargoRocket rocket) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                int amount = rocket.fuelAmount();
                int capacity = rocket.fuelCapacity();
                return switch (index) {
                    case 0 -> amount & 0xFFFF;
                    case 1 -> (amount >>> 16) & 0xFFFF;
                    case 2 -> capacity & 0xFFFF;
                    case 3 -> (capacity >>> 16) & 0xFFFF;
                    case 4 -> {
                        var fluid = rocket.fuelContainer().getFirstFluid();
                        yield fluid.isEmpty() ? -1 : net.minecraft.core.registries.BuiltInRegistries.FLUID.getId(fluid.getFluid());
                    }
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
    }

    public int fuel() {
        return (data.get(1) & 0xFFFF) << 16 | (data.get(0) & 0xFFFF);
    }

    public int capacity() {
        return (data.get(3) & 0xFFFF) << 16 | (data.get(2) & 0xFFFF);
    }

    /** The registry id of the fuel in the tank, -1 for none. */
    public int fluidId() {
        return data.get(4);
    }

    @Override
    public boolean stillValid(Player player) {
        return hold.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        hold.stopOpen(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int holdSize = ROWS * 9;
        if (index < holdSize) {
            if (!moveItemStackTo(stack, holdSize, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, holdSize, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
