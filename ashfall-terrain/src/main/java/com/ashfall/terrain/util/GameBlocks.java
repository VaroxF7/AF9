package com.ashfall.terrain.util;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Questions about blocks that 1.20.1 could answer itself. */
public final class GameBlocks {

    private GameBlocks() {}

    /** 1.20.1's {@code BlockState.blocksMotion()}: by the shape of the block, so also for blocks of mods that are in none of the {@code blocks_motion} tags. */
    @SuppressWarnings("deprecation")
    public static boolean blocksMotion(BlockState s) {
        return !s.is(Blocks.COBWEB) && !s.is(Blocks.BAMBOO_SAPLING) && s.isSolid();
    }

    /** The block at a spot that may lie two chunks away. The game logs an error for each such read from a generating chunk; asking the chunk itself gives the same block without it. */
    public static BlockState farBlock(net.minecraft.world.level.LevelReader level, net.minecraft.core.BlockPos pos) {
        return level instanceof net.minecraft.server.level.WorldGenRegion ? level.getChunk(pos).getBlockState(pos) : level.getBlockState(pos);
    }

    /** The height at a column that may lie two chunks away, as {@code level.getHeight} gives it (see {@link #farBlock}). */
    public static int farHeight(net.minecraft.world.level.LevelReader level, net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z) {
        return level instanceof net.minecraft.server.level.WorldGenRegion ? level.getChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1 : level.getHeight(type, x, z);
    }
}
