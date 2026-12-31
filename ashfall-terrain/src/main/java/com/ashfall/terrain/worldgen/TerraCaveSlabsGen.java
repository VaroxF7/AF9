package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.TerraCaveSlabs;
import com.ashfall.terrain.TerraIceCaveBlocks;

/**
 * Cave slabs: in carved caves (air well below the surface) a half slab of the local rock is set on a floor cell, or hung under a ceiling cell,
 * where a full block of the same cave stands beside it. That turns a one block step into two half steps, so cave floors and ceilings are
 * smooth and walkable. Underground only: nothing here touches the surface, mountains' open slopes or any biome above ground.
 */
public final class TerraCaveSlabsGen {

    private TerraCaveSlabsGen() {}

    /** how far below the surface a cell has to be to count as cave (keeps the open surface and cave mouths out of it) */
    private static final int MIN_DEPTH = 7;
    private static final float CHANCE = 0.6f;

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, RandomSource rand) {
        int minY = level.getMinBuildHeight() + 2;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        TerraSections air = new TerraSections(level, BlockState::isAir);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = chunkPos.getMinBlockX() + lx;
                int z = chunkPos.getMinBlockZ() + lz;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - MIN_DEPTH;
                for (int y = top; y >= minY; y--) {
                    if (!air.mayHold(x, y, z)) {
                        y &= ~15; // nothing but full blocks from here to the bottom of the section
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).isAir()) continue;
                    // floor step: solid cave rock below, headroom above
                    Block below = level.getBlockState(pos.below()).getBlock();
                    if (level.getBlockState(pos.above()).isAir() && TerraCaveSlabs.slabOf(below) != null && lowStep(level, pos, nb, below)
                            && stepBeside(level, pos, nb, below) && rand.nextFloat() < CHANCE) {
                        place(level, pos, TerraCaveSlabs.slabOf(below), SlabType.BOTTOM);
                        continue;
                    }
                    // ceiling step: solid cave rock above, room below
                    Block above = level.getBlockState(pos.above()).getBlock();
                    if (level.getBlockState(pos.below()).isAir() && TerraCaveSlabs.slabOf(above) != null && TerraIceCaveBlocks.slabOf(above) == null
                            && stepBeside(level, pos, nb, above) && rand.nextFloat() < CHANCE) {
                        place(level, pos, TerraCaveSlabs.slabOf(above), SlabType.TOP);
                    }
                }
            }
        }
    }

    /** one horizontal neighbour is a full block of the same material at this height, another is open air, and nothing wet or hot is around */
    private static boolean stepBeside(WorldGenLevel level, BlockPos pos, BlockPos.MutableBlockPos nb, Block material) {
        boolean solid = false;
        boolean open = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            nb.setWithOffset(pos, d);
            BlockState s = level.getBlockState(nb);
            if (!s.getFluidState().isEmpty()) return false;
            if (s.getBlock() == material) solid = true;
            else if (s.isAir()) open = true;
        }
        return solid && open && level.getBlockState(pos).getFluidState().isEmpty();
    }

    /** In the ice caves slabs only help over a step one block high; the feet of walls and the roofs stay whole blocks. */
    private static boolean lowStep(WorldGenLevel level, BlockPos pos, BlockPos.MutableBlockPos nb, Block material) {
        if (TerraIceCaveBlocks.slabOf(material) == null) return true;
        boolean step = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(nb.setWithOffset(pos, d)).getBlock() != material) continue;
            if (!level.getBlockState(nb.move(Direction.UP)).isAir()) return false;
            step = true;
        }
        return step;
    }

    private static void place(WorldGenLevel level, BlockPos pos, Block slab, SlabType type) {
        level.setBlock(pos, slab.defaultBlockState().setValue(SlabBlock.TYPE, type), 2);
    }
}
