package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Safety net for two-block plants (tall grass, large ferns, foxglove, cattails, flowers). A world generation region sends no block updates,
 * so when a later pass or a neighbouring chunk's decoration takes one half away or the ground below it (a tree trunk or its Dynamic Trees
 * root soil written over the lower half and removed again by the tree guard, leaf sweep or root sweep, a cave ramp, a village's ground), the other half stays:
 * a floating top half with air below it, or a bottom half cut off. Looks at the chunk and its ring, bottom up, and removes every half whose partner
 * or ground is missing (so a top half over a missing bottom half goes first and the bottom half then has no top and goes too).
 */
final class TerraTallPlantSweep {
    private TerraTallPlantSweep() {}

    static boolean isTallPlant(BlockState s) {
        return s.getBlock() instanceof DoublePlantBlock && s.hasProperty(DoublePlantBlock.HALF);
    }

    static void sweep(WorldGenLevel level, ChunkPos chunkPos) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        for (int cx = chunkPos.x - 1; cx <= chunkPos.x + 1; cx++) {
            for (int cz = chunkPos.z - 1; cz <= chunkPos.z + 1; cz++) {
                ChunkAccess chunk = TerraSections.chunkAt(level, cx, cz);
                if (chunk == null) continue; // outside the region: not ours to change
                int minX = cx << 4;
                int minZ = cz << 4;
                LevelChunkSection[] sections = chunk.getSections();
                int minSection = chunk.getMinSection();
                for (int si = 0; si < sections.length; si++) {
                    LevelChunkSection section = sections[si];
                    if (section.hasOnlyAir() || !section.maybeHas(TerraTallPlantSweep::isTallPlant)) continue;
                    int baseY = (minSection + si) << 4;
                    for (int ly = 0; ly < 16; ly++) {
                        int y = baseY + ly;
                        if (y < minY || y >= maxY) continue;
                        for (int lx = 0; lx < 16; lx++) {
                            for (int lz = 0; lz < 16; lz++) {
                                BlockState s = section.getBlockState(lx, ly, lz);
                                if (!isTallPlant(s)) continue;
                                pos.set(minX + lx, y, minZ + lz);
                                if (!isComplete(level, pos, s, minY, maxY)) remove(level, pos, s);
                            }
                        }
                    }
                }
            }
        }
    }

    /** the partner half of the same plant is there and a lower half has ground under it */
    private static boolean isComplete(WorldGenLevel level, BlockPos.MutableBlockPos pos, BlockState s, int minY, int maxY) {
        int y = pos.getY();
        boolean lower = s.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER;
        int partnerY = lower ? y + 1 : y - 1;
        if (partnerY < minY || partnerY >= maxY) return false;
        BlockState partner = level.getBlockState(pos.setY(partnerY));
        pos.setY(y);
        if (partner.getBlock() != s.getBlock() || !partner.hasProperty(DoublePlantBlock.HALF)
                || partner.getValue(DoublePlantBlock.HALF) != (lower ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER)) {
            return false;
        }
        if (!lower) return true;
        if (y - 1 < minY) return false;
        BlockState ground = level.getBlockState(pos.setY(y - 1));
        pos.setY(y);
        // air, or a block you can walk through that holds no fluid (a plant, snow-free gap): nothing to stand on. Water is fine (cattails stand in it).
        return !(ground.isAir() || (ground.getFluidState().isEmpty() && ground.getCollisionShape(level, pos).isEmpty() && !ground.is(Blocks.SNOW)));
    }

    private static void remove(WorldGenLevel level, BlockPos pos, BlockState s) {
        level.setBlock(pos, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : s.getFluidState().createLegacyBlock(), 2);
    }
}
