package brachy.modularui.utils.handlers.fluid;

import net.neoforged.neoforge.transfer.CombinedResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

public class CombinedFluidHandlerWrapper extends CombinedResourceHandler<FluidResource> {

    @SafeVarargs
    public CombinedFluidHandlerWrapper(ResourceHandler<FluidResource>... handlers) {
        super(handlers);
    }
}
