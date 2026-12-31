package brachy.modularui.screen;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;

import org.jetbrains.annotations.Nullable;

/**
 * Implemented on every container screen by a mixin.
 */
public interface IClickableContainerScreen {

    void modularui$setClickedSlot(@Nullable Slot slot);

    @Nullable
    Slot modularui$getClickedSlot();

    /**
     * Sets the slot which is seen as hovered. Only has an effect on ModularUI screens.
     */
    void modularui$setHoveredSlot(@Nullable Slot slot);

    /**
     * Returns the hovered slot. Works for every container screen.
     */
    @Nullable
    Slot modularui$getHoveredSlot();

    /**
     * Vanilla identifies slots by their widgets. This returns the (always same) widget for a slot of this screen.
     */
    SlotWidget modularui$getSlotWidget(Slot slot);
}
