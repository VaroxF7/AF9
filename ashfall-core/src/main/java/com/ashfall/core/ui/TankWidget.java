package com.ashfall.core.ui;

import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;

import brachy.modularui.value.sync.FluidSlotSyncHandler;
import brachy.modularui.widgets.slot.FluidSlot;

/** A tank of a page. The slot itself is ModularUI's; {@link UiHost} puts it at this place. */
public class TankWidget extends Widget {

    private final IFluidHandler tank;
    private final boolean canDrain, canFill;

    public TankWidget(IFluidHandler tank, int x, int y, boolean canDrain, boolean canFill) {
        this(tank, x, y, 18, 18, canDrain, canFill);
    }

    public TankWidget(IFluidHandler tank, int x, int y, int width, int height, boolean canDrain, boolean canFill) {
        super(x, y, width, height);
        this.tank = tank;
        this.canDrain = canDrain;
        this.canFill = canFill;
    }

    FluidSlot make() {
        return new FluidSlot().syncHandler(new FluidSlotSyncHandler(tank.asResource()).canFillSlot(canFill)
                .canDrainSlot(canDrain).controlsAmount(true)).alwaysShowFull(false).disableThemeBackground(true);
    }
}
