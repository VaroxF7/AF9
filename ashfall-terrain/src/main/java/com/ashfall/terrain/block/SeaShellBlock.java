package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A firm thing that sits on the sea floor (barrel sponge, giant clam): lives in water like the sea plants, but is solid enough to stand on. */
public class SeaShellBlock extends SeaPlantBlock {

    private final VoxelShape shape;

    public SeaShellBlock(Properties properties, double inset, double height) {
        super(properties, height);
        this.shape = Block.box(inset, 0.0D, inset, 16.0D - inset, height, 16.0D - inset);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }
}
