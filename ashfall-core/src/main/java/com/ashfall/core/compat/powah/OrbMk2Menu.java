package com.ashfall.core.compat.powah;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ResourceHandlerSlot;

import owmii.powah.lib.logistics.energy.Energy;

/**
 * The screen of the Energizing Orb Mk2: the six input slots (a stack each), the mold, the product and the charge. On the
 * server the slots are the orb's inventory; on the client a plain one the server fills.
 */
public class OrbMk2Menu extends AbstractContainerMenu {

    public static final int PRODUCT = 0;
    public static final int FIRST_INPUT = 1;
    public static final int INPUTS = 6;
    /** The mold slot: it takes the items recipes keep, and stays out of the six input slots. */
    public static final int MOLD = 7;
    private static final int PLAYER_START = OrbMk2BlockEntity.SIZE;
    private static final int PLAYER_END = PLAYER_START + 36;

    // positions in the picture (the screen draws the same)
    public static final int INPUT_X = 30;
    public static final int INPUT_Y = 18;
    public static final int PRODUCT_X = 134;
    public static final int PRODUCT_Y = 28;
    public static final int MOLD_X = 8;
    public static final int MOLD_Y = 36;

    private final ContainerData data;
    private final BlockPos pos;
    private final ContainerLevelAccess access;

    public OrbMk2Menu(int id, Inventory playerInventory, ItemStacksResourceHandler items, ContainerData data, BlockPos pos) {
        super(OrbMk2.MENU.get(), id);
        this.data = data;
        this.pos = pos;
        this.access = ContainerLevelAccess.create(playerInventory.player.level(), pos);
        addSlot(new ProductSlot(items, PRODUCT, PRODUCT_X, PRODUCT_Y));
        for (int i = 0; i < INPUTS; i++) {
            addSlot(new ResourceHandlerSlot(items, items::set, FIRST_INPUT + i, INPUT_X + (i % 3) * 18, INPUT_Y + (i / 3) * 18, Slot.Section.CONTAINER));
        }
        addSlot(new MoldSlot(items, MOLD, MOLD_X, MOLD_Y, playerInventory.player));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, 9 + row * 9 + col, 8 + col * 18, 94 + row * 18, Slot.Section.INVENTORY));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 8 + col * 18, 152, Slot.Section.HOTBAR));
        addDataSlots(data);
    }

    /** The client's menu: plain slots, the numbers come in data slots. */
    public static OrbMk2Menu client(int id, Inventory playerInventory, RegistryFriendlyByteBuf buffer) {
        return new OrbMk2Menu(id, playerInventory, new ItemStacksResourceHandler(OrbMk2BlockEntity.SIZE), new SimpleContainerData(OrbData.COUNT),
                buffer.readBlockPos());
    }

    public BlockPos pos() {
        return pos;
    }

    /** The charge in the orb, in RF. */
    public long stored() {
        return (data.get(1) & 0xFFFFL) << 16 | (data.get(0) & 0xFFFFL);
    }

    /** What the recipe in the orb needs, in RF; 0 for none. */
    public long required() {
        return (data.get(3) & 0xFFFFL) << 16 | (data.get(2) & 0xFFFFL);
    }

    public boolean hasRecipe() {
        return (data.get(4) & 1) != 0;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, OrbMk2.BLOCK.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < PLAYER_START) {
            // out of the orb, into the inventory
            if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (OrbMolds.isMold(player.level(), stack) && moveItemStackTo(stack, MOLD, MOLD + 1, false)) {
            // a mold goes to its own slot first
        } else if (!moveItemStackTo(stack, FIRST_INPUT, FIRST_INPUT + INPUTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    /** The mold slot: only items some recipe keeps (the recipes are on both sides, so the client refuses too). */
    private static final class MoldSlot extends ResourceHandlerSlot {

        private final Player player;

        MoldSlot(ItemStacksResourceHandler items, int index, int x, int y, Player player) {
            super(items, items::set, index, x, y, Section.CONTAINER);
            this.player = player;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return OrbMolds.isMold(player.level(), stack) && super.mayPlace(stack);
        }
    }

    /** The product: taken, not put into. */
    private static final class ProductSlot extends ResourceHandlerSlot {

        ProductSlot(ItemStacksResourceHandler items, int index, int x, int y) {
            super(items, items::set, index, x, y, Section.CONTAINER);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    /** The numbers of the orb for the screen, in 16-bit halves (a data slot goes over the wire as a short). */
    public static final class OrbData implements ContainerData {

        static final int COUNT = 5;

        private final OrbMk2BlockEntity orb;

        public OrbData(OrbMk2BlockEntity orb) {
            this.orb = orb;
        }

        @Override
        public int get(int index) {
            Energy buffer = orb.getBuffer();
            switch (index) {
                case 0: return (int) (buffer.getStored() & 0xFFFFL);
                case 1: return (int) ((buffer.getStored() >>> 16) & 0xFFFFL);
                case 2: return (int) (buffer.getCapacity() & 0xFFFFL);
                case 3: return (int) ((buffer.getCapacity() >>> 16) & 0xFFFFL);
                case 4: return orb.containRecipe() ? 1 : 0;
                default: return 0;
            }
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return COUNT;
        }
    }
}
