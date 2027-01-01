package com.ashfall.space.menu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;

import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.entity.RocketEntity;

/** The rocket's hold: nine cargo slots and a slot that empties fuel buckets into the tank. */
public class RocketMenu extends AbstractContainerMenu {
    public static final int CARGO_X = 62;
    public static final int CARGO_Y = 20;
    public static final int FUEL_X = 134;
    public static final int FUEL_Y = 56;
    public static final int INVENTORY_Y = 102;

    private final RocketEntity rocket;
    private final Container fuelSlot = new SimpleContainer(1);

    public RocketMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(id, inventory, find(inventory.player, buf.readVarInt()));
    }

    private static RocketEntity find(Player player, int entityId) {
        if (player.level().getEntity(entityId) instanceof RocketEntity rocket) {
            return rocket;
        }
        throw new IllegalStateException("Rocket " + entityId + " is not known to the client");
    }

    public RocketMenu(int id, Inventory inventory, RocketEntity rocket) {
        super(SpaceRegistry.ROCKET_MENU.get(), id);
        this.rocket = rocket;
        for (int i = 0; i < RocketEntity.CARGO; i++) {
            this.addSlot(new Slot(rocket.cargo(), i, CARGO_X + i % 3 * 18, CARGO_Y + i / 3 * 18, Slot.Section.CONTAINER));
        }
        this.addSlot(new Slot(this.fuelSlot, 0, FUEL_X, FUEL_Y, Slot.Section.FUEL) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return isFuel(stack);
            }
        });
        this.addStandardInventorySlots(inventory, 8, INVENTORY_Y);
    }

    private static boolean isFuel(ItemStack stack) {
        return FluidUtil.getFirstStackContained(stack).is(SpaceRegistry.ROCKET_FUELS);
    }

    public RocketEntity rocket() {
        return this.rocket;
    }

    @Override
    public void broadcastChanges() {
        if (isFuel(this.fuelSlot.getItem(0))) {
            var access = ItemAccess.forHandlerIndex(VanillaContainerWrapper.of(this.fuelSlot), 0);
            var item = access.getCapability(Capabilities.Fluid.ITEM);
            if (item != null) {
                ResourceHandlerUtil.move(item, this.rocket.tank(), resource -> true, Integer.MAX_VALUE, null);
            }
        }
        super.broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int own = RocketEntity.CARGO + 1;
        if (index < own) {
            if (!this.moveItemStackTo(stack, own, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!(isFuel(stack) && this.moveItemStackTo(stack, RocketEntity.CARGO, own, false)) && !this.moveItemStackTo(stack, 0, RocketEntity.CARGO, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide()) {
            this.clearContainer(player, this.fuelSlot);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return !this.rocket.isRemoved() && !this.rocket.isFlying() && this.rocket.getBoundingBox().distanceToSqr(player.getEyePosition()) < 64;
    }
}
