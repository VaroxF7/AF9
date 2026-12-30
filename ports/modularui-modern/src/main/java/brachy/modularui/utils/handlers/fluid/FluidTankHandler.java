package brachy.modularui.utils.handlers.fluid;

import net.neoforged.neoforge.transfer.RangedResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

public final class FluidTankHandler {

    private FluidTankHandler() {}

    public static ResourceHandler<FluidResource> getTankFluidHandler(ResourceHandler<FluidResource> handler, int index) {
        if (index == 0 && handler.size() == 1) {
            return handler;
        }
        return RangedResourceHandler.ofSingleIndex(handler, index);
    }
}
