package com.ashfall.core.mixin.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sugar cane stands in the water instead of beside it. The bottom stalk is waterlogged (a new {@code waterlogged}
 * property, false by default), sits on sand, dirt, mud, clay or gravel, and the water is exactly one block deep: water
 * above the bottom stalk means it cannot stand (or place) there. Stalks on top of stalks need only the stalk below,
 * so a plant still grows 3 high.
 */
@Mixin(SugarCaneBlock.class)
public abstract class SugarCaneWaterloggedMixin extends Block {

    private SugarCaneWaterloggedMixin(Properties properties) {
        super(properties);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ashfall$dryByDefault(CallbackInfo ci) {
        this.registerDefaultState(this.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
    }

    @Inject(method = "createBlockStateDefinition", at = @At("TAIL"))
    private void ashfall$addWaterlogged(StateDefinition.Builder<Block, BlockState> builder, CallbackInfo ci) {
        builder.add(BlockStateProperties.WATERLOGGED);
    }

    /** A waterlogged stalk holds a block of still water. */
    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(BlockStateProperties.WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }

    /** A stalk placed into a still water block is waterlogged. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return this.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, fluid.is(FluidTags.WATER) && fluid.isSource());
    }

    @Inject(method = "canSurvive", at = @At("HEAD"), cancellable = true)
    private void ashfall$standInWater(BlockState state, LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState below = level.getBlockState(pos.below());
        if (below.getBlock() instanceof SugarCaneBlock) {
            cir.setReturnValue(true);
            return;
        }
        boolean soil = below.is(BlockTags.SUPPORTS_SUGAR_CANE) || below.is(BlockTags.SAND) || below.is(BlockTags.DIRT) || below.is(Blocks.CLAY) || below.is(Blocks.GRAVEL);
        cir.setReturnValue(soil && state.getValue(BlockStateProperties.WATERLOGGED) && level.getFluidState(pos.above()).isEmpty());
    }

    @Inject(method = "updateShape", at = @At("HEAD"))
    private void ashfall$keepWaterFlowing(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
            BlockPos neighbourPos, BlockState neighbour, RandomSource random, CallbackInfoReturnable<BlockState> cir) {
        if (state.getValue(BlockStateProperties.WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
    }
}
