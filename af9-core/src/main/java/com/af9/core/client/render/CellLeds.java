package com.af9.core.client.render;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.HashMap;
import java.util.Map;

/**
 * The status light of a cell in a Storage Bay, as on the ME Drive: green empty, blue holding something, amber when every type
 * slot is used, red when full, and a dim grey for something AE2 does not read. The state is read from the stack on the
 * client (AE2's cell inventory, about once a second for each slot) and only where AE2 is loaded.
 */
final class CellLeds {

    private static final float[] GREEN = { 0.35F, 1F, 0.35F }, BLUE = { 0.3F, 0.7F, 1F }, AMBER = { 1F, 0.7F, 0.1F },
            RED = { 1F, 0.2F, 0.2F }, GREY = { 0.35F, 0.37F, 0.4F };
    private static final Map<Long, Object[]> CACHE = new HashMap<>();
    private static final boolean AE2 = ModList.get().isLoaded("ae2");

    private CellLeds() {}

    static float[] color(long pos, int slot, ItemStack stack, long now) {
        if (!AE2) return GREEN;
        long key = pos * 64 + slot;
        Object[] entry = CACHE.get(key);
        int tag = stack.getItem().hashCode() * 31 + (stack.getTag() == null ? 0 : stack.getTag().hashCode());
        if (entry == null || (int) entry[0] != tag || now - (long) entry[2] >= 20) {
            entry = new Object[] { tag, state(stack), now };
            CACHE.put(key, entry);
        }
        return (float[]) entry[1];
    }

    private static float[] state(ItemStack stack) {
        try {
            return Ae2Cells.state(stack);
        } catch (RuntimeException | LinkageError e) {
            return GREY;
        }
    }

    /** Touches AE2 classes, so it is only loaded where AE2 is. */
    private static final class Ae2Cells {

        static float[] state(ItemStack stack) {
            var cell = appeng.api.storage.StorageCells.getCellInventory(stack, null);
            if (cell == null) return GREY;
            return switch (cell.getStatus()) {
                case EMPTY -> GREEN;
                case NOT_EMPTY -> BLUE;
                case TYPES_FULL -> AMBER;
                case FULL -> RED;
                default -> GREY;
            };
        }
    }
}
