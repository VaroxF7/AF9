package com.ashfall.terrain.block;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;

/**
 * A two-block wild plant (foxglove, fireweed, cattail). With {@code wet} it also stands on sand, gravel, clay and mud
 * so cattails can grow on the shore.
 */
public class TallWildPlantBlock extends DoublePlantBlock {

    private final boolean wet;

    public TallWildPlantBlock(Properties properties, boolean wet) {
        super(properties);
        this.wet = wet;
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        if (super.mayPlaceOn(state, level, pos)) return true;
        return wet && (state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.MUD));
    }
}
