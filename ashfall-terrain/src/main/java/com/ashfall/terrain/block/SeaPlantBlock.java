package com.ashfall.terrain.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A one-block underwater plant (sea lettuce, eelgrass) with its own height. Behaves like seagrass but is not bonemealed. */
public class SeaPlantBlock extends SeagrassBlock {

    private final VoxelShape shape;

    public SeaPlantBlock(Properties properties, double height) {
        super(properties);
        this.shape = Block.box(2.0D, 0.0D, 2.0D, 14.0D, height, 14.0D);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
        return false;
    }
}
