package brachy.modularui.utils.handlers.fluid;

import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;

public class MultiTankFluidHandler extends FluidStacksResourceHandler implements IMultiTankFluidHandler {

    public MultiTankFluidHandler() {
        super(0, 0);
    }

    public MultiTankFluidHandler(int count, int capacity) {
        super(count, capacity);
    }
}
