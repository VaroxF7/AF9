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
}
