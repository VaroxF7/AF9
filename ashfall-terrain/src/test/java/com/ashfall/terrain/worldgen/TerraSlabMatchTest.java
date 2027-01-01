package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.Test;

/** A slab on a block that becomes another rock must become that rock's slab, or vanish when it has none. */
class TerraSlabMatchTest {
    private static Block lookup(Block b) {
        if (b == Blocks.STONE) return Blocks.STONE_SLAB;
        if (b == Blocks.GRANITE) return Blocks.GRANITE_SLAB;
        return null;
    }

    @Test
    void stoneSlabFollowsNewRock() {
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState out = TerraRockLayers.matchSlab(slab, Blocks.GRANITE.defaultBlockState(), TerraSlabMatchTest::lookup);
        assertSame(Blocks.GRANITE_SLAB, out.getBlock());
        assertEquals(SlabType.BOTTOM, out.getValue(SlabBlock.TYPE));
    }

    @Test
    void noMatchingSlabRemovesIt() {
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        assertEquals(Blocks.AIR, TerraRockLayers.matchSlab(slab, Blocks.DIORITE.defaultBlockState(), TerraSlabMatchTest::lookup).getBlock());
    }

    @Test
    void otherBlocksAreLeftAlone() {
        BlockState other = Blocks.GRANITE_SLAB.defaultBlockState();
        assertSame(other, TerraRockLayers.matchSlab(other, Blocks.GRANITE.defaultBlockState(), TerraSlabMatchTest::lookup));
        BlockState air = Blocks.AIR.defaultBlockState();
        assertSame(air, TerraRockLayers.matchSlab(air, Blocks.GRANITE.defaultBlockState(), TerraSlabMatchTest::lookup));
    }
}
