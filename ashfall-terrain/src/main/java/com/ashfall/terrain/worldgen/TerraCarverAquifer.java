package com.ashfall.terrain.worldgen;

import java.util.Arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * What fills a cave of the game's carvers in a Terra world: air, water, lava, or the rock stays.
 *
 * <p>Terra is not a noise generator, so the game of 1.20.1 gave it an empty noise router, and its aquifer, asked by the carvers, found every noise at zero and no
 * preliminary surface. What was left of it is this: every aquifer cell holds the world's own fluid at the height of its centre (lava under y -54, else the sea),
 * and where a cell of lava meets a cell of water a wall of rock stands between them. The aquifer of 26.4 reads that empty router in another way, so the rule is kept
 * here as it was, with the same cell centres.
 */
final class TerraCarverAquifer {
    private static final int CELL_XZ = 16, CELL_Y = 12;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
    /** a cell of lava lies under this */
    static final int LAVA_LEVEL = -54;
    private static final double FLOWING = similarity(10 * 10, 12 * 12);

    private final PositionalRandomFactory random;
    private final BlockState sea;
    private final int seaLevel;
    private final int lavaBelow;
    private final int minX, minY, minZ, sizeX, sizeZ;
    private final long[] centres;
    private boolean flows;

    TerraCarverAquifer(PositionalRandomFactory random, ChunkPos chunk, int minY, int height, int seaLevel, BlockState sea) {
        this.random = random;
        this.sea = sea;
        this.seaLevel = seaLevel;
        this.lavaBelow = Math.min(LAVA_LEVEL, seaLevel);
        this.minX = Math.floorDiv(chunk.getMinBlockX(), CELL_XZ) - 1;
        this.minZ = Math.floorDiv(chunk.getMinBlockZ(), CELL_XZ) - 1;
        this.sizeX = Math.floorDiv(chunk.getMaxBlockX(), CELL_XZ) + 1 - this.minX + 1;
        this.sizeZ = Math.floorDiv(chunk.getMaxBlockZ(), CELL_XZ) + 1 - this.minZ + 1;
        this.minY = Math.floorDiv(minY, CELL_Y) - 1;
        int sizeY = Math.floorDiv(minY + height, CELL_Y) + 1 - this.minY + 1;
        this.centres = new long[this.sizeX * sizeY * this.sizeZ];
        Arrays.fill(this.centres, Long.MAX_VALUE);
    }

    /** true when the block last asked for lies where fluids may flow, so a fluid there has to be ticked once the chunk is in the world */
    boolean flows() {
        return this.flows;
    }

    /** the block a carver leaves at a place, null where the rock stays */
    BlockState at(int x, int y, int z) {
        if (y < this.lavaBelow) {
            this.flows = false;
            return LAVA;
        }
        int cellX = Math.floorDiv(x - 5, CELL_XZ), cellY = Math.floorDiv(y + 1, CELL_Y), cellZ = Math.floorDiv(z - 5, CELL_XZ);
        int first = Integer.MAX_VALUE, second = Integer.MAX_VALUE, third = Integer.MAX_VALUE;
        long nearest = 0L, next = 0L, last = 0L;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = 0; dz <= 1; dz++) {
                    long centre = this.centre(cellX + dx, cellY + dy, cellZ + dz);
                    int ox = BlockPos.getX(centre) - x, oy = BlockPos.getY(centre) - y, oz = BlockPos.getZ(centre) - z;
                    int distance = ox * ox + oy * oy + oz * oz;
                    if (first >= distance) {
                        last = next;
                        next = nearest;
                        nearest = centre;
                        third = second;
                        second = first;
                        first = distance;
                    } else if (second >= distance) {
                        last = next;
                        next = centre;
                        third = second;
                        second = distance;
                    } else if (third >= distance) {
                        last = centre;
                        third = distance;
                    }
                }
            }
        }
        boolean lavaCell = this.isLava(nearest);
        BlockState here = this.fluid(lavaCell, y);
        double closeness = similarity(first, second);
        if (closeness <= 0.0) {
            this.flows = closeness >= FLOWING;
            return here;
        }
        if (here == this.sea && here.is(Blocks.WATER) && y - 1 < this.lavaBelow) {
            this.flows = true;
            return here;
        }
        boolean lavaNext = this.isLava(next);
        if (closeness * this.pressure(y, lavaCell, lavaNext) > 0.0) return this.rock();
        boolean lavaLast = this.isLava(last);
        double toThird = similarity(first, third);
        if (toThird > 0.0 && closeness * toThird * this.pressure(y, lavaCell, lavaLast) > 0.0) return this.rock();
        double between = similarity(second, third);
        if (between > 0.0 && closeness * between * this.pressure(y, lavaNext, lavaLast) > 0.0) return this.rock();
        this.flows = true;
        return here;
    }

    private BlockState rock() {
        this.flows = false;
        return null;
    }

    private BlockState fluid(boolean lavaCell, int y) {
        if (lavaCell) return y < LAVA_LEVEL ? LAVA : AIR;
        return y < this.seaLevel ? this.sea : AIR;
    }

    private boolean isLava(long centre) {
        return BlockPos.getY(centre) < this.lavaBelow;
    }

    private long centre(int x, int y, int z) {
        int index = ((y - this.minY) * this.sizeZ + z - this.minZ) * this.sizeX + x - this.minX;
        long known = this.centres[index];
        if (known == Long.MAX_VALUE) {
            RandomSource at = this.random.at(x, y, z);
            known = BlockPos.asLong(x * CELL_XZ + at.nextInt(10), y * CELL_Y + at.nextInt(9), z * CELL_XZ + at.nextInt(10));
            this.centres[index] = known;
        }
        return known;
    }

    private static double similarity(int near, int far) {
        return 1.0 - Math.abs(far - near) / 25.0;
    }

    /** how hard two neighbouring cells press on each other at a height: rock stands where it is positive (the barrier noise is zero) */
    private double pressure(int y, boolean lavaA, boolean lavaB) {
        BlockState a = this.fluid(lavaA, y), b = this.fluid(lavaB, y);
        if (a.is(Blocks.LAVA) && b.is(Blocks.WATER) || a.is(Blocks.WATER) && b.is(Blocks.LAVA)) return 2.0;
        int levelA = lavaA ? LAVA_LEVEL : this.seaLevel, levelB = lavaB ? LAVA_LEVEL : this.seaLevel;
        int apart = Math.abs(levelA - levelB);
        if (apart == 0) return 0.0;
        double above = y + 0.5 - 0.5 * (levelA + levelB);
        double inside = apart / 2.0 - Math.abs(above);
        if (above > 0.0) return 2.0 * (inside > 0.0 ? inside / 1.5 : inside / 2.5);
        inside += 3.0;
        return 2.0 * (inside > 0.0 ? inside / 3.0 : inside / 10.0);
    }
}
