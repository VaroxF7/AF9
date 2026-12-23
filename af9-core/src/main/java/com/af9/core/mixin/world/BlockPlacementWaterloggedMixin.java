package com.af9.core.mixin.world;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A sugar cane stalk placed into a still water block is waterlogged (see {@link SugarCaneWaterloggedMixin}). */
@Mixin(Block.class)
public abstract class BlockPlacementWaterloggedMixin {

    @Inject(method = "getStateForPlacement", at = @At("RETURN"), cancellable = true)
    private void af9$caneInWater(BlockPlaceContext context, CallbackInfoReturnable<BlockState> cir) {
        BlockState state = cir.getReturnValue();
        if (state != null && state.getBlock() instanceof SugarCaneBlock && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
            cir.setReturnValue(state.setValue(BlockStateProperties.WATERLOGGED, fluid.is(FluidTags.WATER) && fluid.isSource()));
        }
    }
}
