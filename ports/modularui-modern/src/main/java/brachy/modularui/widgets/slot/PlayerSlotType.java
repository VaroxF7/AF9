package brachy.modularui.widgets.slot;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.item.ResourceHandlerSlot;

public enum PlayerSlotType {

    HOTBAR,
    MAIN_INVENTORY,
    OFFHAND,
    ARMOR;

    public static PlayerSlotType getPlayerSlotType(Slot slot) {
        int index = slot.getSlotIndex();
        if (index < 0 || index > 40) return null;
        if (slot instanceof ResourceHandlerSlot rhs) {
            if (!(rhs.getResourceHandler() instanceof PlayerInventoryWrapper) && !(slot.container instanceof Inventory)) {
                return null;
            }
        } else if (!(slot.container instanceof Inventory)) {
            return null;
        }
        if (index < 9) return HOTBAR;
        if (index < 36) return MAIN_INVENTORY;
        if (index < 40) return ARMOR;
        return OFFHAND;
    }
}
