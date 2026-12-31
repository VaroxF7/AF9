package com.gregtechceu.gtceu.api.transfer.fluid;

import net.neoforged.neoforge.fluids.FluidStack;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;

public interface IFluidHandlerModifiable extends IFluidHandler {

    void setFluidInTank(int tank, FluidStack stack);

    default boolean supportsFill(int tank) {
        return true;
    }

    default boolean supportsDrain(int tank) {
        return true;
    }
}
