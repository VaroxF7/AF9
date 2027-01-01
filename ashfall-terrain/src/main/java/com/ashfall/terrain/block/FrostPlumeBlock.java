package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Feathery spires of frost, one block high or ({@code tall}) nearly two. The tall ones reach into the block above without taking it. */
public class FrostPlumeBlock extends IcePlantBlock {
    public static final BooleanProperty TALL = BooleanProperty.create("tall");
    private static final VoxelShape TALL_SHAPE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 28.0D, 14.0D);

    public FrostPlumeBlock(Properties properties) {
        super(properties, 15.0D);
        registerDefaultState(stateDefinition.any().setValue(TALL, Boolean.FALSE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TALL);
    }

    /** Tall where there is air above it and the player is not sneaking. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(TALL, !context.isSecondaryUseActive() && context.getLevel().getBlockState(context.getClickedPos().above()).isAir());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(TALL) ? TALL_SHAPE : super.getShape(state, level, pos, context);
    }
}
