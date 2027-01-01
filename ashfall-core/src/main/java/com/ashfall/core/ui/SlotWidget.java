package com.ashfall.core.ui;

import com.gregtechceu.gtceu.api.transfer.handler.IItemHandler;

import net.minecraft.world.item.ItemStack;

import brachy.modularui.widgets.slot.ItemSlot;
import brachy.modularui.widgets.slot.ModularSlot;

/** An item slot of a page. The slot itself is ModularUI's; {@link UiHost} puts it at this place. */
public class SlotWidget extends Widget {

    public final IItemHandler handler;
    public final int index;
    private final boolean canTake, canPut;

    public SlotWidget(IItemHandler handler, int index, int x, int y) {
        this(handler, index, x, y, true, true);
    }

    public SlotWidget(IItemHandler handler, int index, int x, int y, boolean canTake, boolean canPut) {
        super(x, y, 18, 18);
        this.handler = handler;
        this.index = index;
        this.canTake = canTake;
        this.canPut = canPut;
    }

    public SlotWidget setBackgroundTexture(IGuiTexture texture) {
        setBackground(texture);
        return this;
    }

    public ItemStack getItem() {
        return handler.getStackInSlot(index);
    }

    /** Whether this stack may go in, on top of what the handler says. */
    public boolean canPutStack(ItemStack stack) {
        return canPut;
    }

    ItemSlot make() {
        ModularSlot slot = new ModularSlot(handler.asResource(), index).accessibility(canPut, canTake)
                .filter(this::canPutStack).singletonSlotGroup();
        ItemSlot made = new ItemSlot().slot(slot).disableThemeBackground(true);
        if (!getTooltipTexts().isEmpty()) {
            made.tooltip(tooltip -> {
                if (slot.getItem().isEmpty()) getTooltipTexts().forEach(line -> tooltip.addLine(line));
            });
        }
        return made;
    }
}
