package com.af9.core.mixin.world;

import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A waterlogged sugar cane stalk holds a block of still water (see {@link SugarCaneWaterloggedMixin}). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateFluidMixin {

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void af9$caneWater(CallbackInfoReturnable<FluidState> cir) {
        BlockState self = (BlockState) (Object) this;
        if (self.getBlock() instanceof SugarCaneBlock && self.getValue(BlockStateProperties.WATERLOGGED)) {
            cir.setReturnValue(Fluids.WATER.getSource(false));
        }
    }
}
