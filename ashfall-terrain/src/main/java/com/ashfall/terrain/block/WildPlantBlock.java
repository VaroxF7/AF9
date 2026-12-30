package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A small wild plant or flower (buttercup, heather ...) that grows on soil. Own height, no effects. */
public class WildPlantBlock extends VegetationBlock {

    private final VoxelShape shape;

    public WildPlantBlock(Properties properties, double height) {
        super(properties);
        this.shape = Block.box(3.0D, 0.0D, 3.0D, 13.0D, height, 13.0D);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }
}
