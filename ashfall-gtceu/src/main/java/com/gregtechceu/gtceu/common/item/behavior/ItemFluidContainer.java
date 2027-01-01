package com.gregtechceu.gtceu.common.item.behavior;

import com.gregtechceu.gtceu.api.item.component.IRecipeRemainder;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidInstance;
import com.gregtechceu.gtceu.api.transfer.handler.FluidUtil;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler.FluidAction;

public class ItemFluidContainer implements IRecipeRemainder {

    @Override
    public ItemStack getRecipeRemained(ItemStack itemStack) {
        return FluidUtil.getFluidHandler(itemStack).map(handler -> {
            var drained = handler.drain(FluidInstance.BUCKET_VOLUME, FluidAction.SIMULATE);
            if (drained.getAmount() != FluidInstance.BUCKET_VOLUME) return ItemStack.EMPTY;
            handler.drain(FluidInstance.BUCKET_VOLUME, FluidAction.EXECUTE);
            return ItemStack.EMPTY;
        }).orElse(itemStack);
    }
}
