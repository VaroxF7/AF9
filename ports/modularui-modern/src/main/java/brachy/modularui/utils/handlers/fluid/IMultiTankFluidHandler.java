package brachy.modularui.utils.handlers.fluid;

import net.neoforged.neoforge.transfer.RangedResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

public interface IMultiTankFluidHandler extends ResourceHandler<FluidResource> {

    default ResourceHandler<FluidResource> getFluidTank(int index) {
        return RangedResourceHandler.ofSingleIndex(this, index);
    }
}
