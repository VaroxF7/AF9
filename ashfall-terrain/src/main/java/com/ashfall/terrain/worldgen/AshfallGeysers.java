package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Geysers and hot springs on volcanic ground, standing in for the Terralith (Yellowstone) geysers Novigen no longer
 * has. Written fresh from vanilla blocks: a calcite-sinter chimney filled with water over a soul sand vent, so the
 * water column visibly bubbles upward, ringed by a basalt mound, plus small steaming (magma-floored) pools.
 */
public final class AshfallGeysers {

    private AshfallGeysers() {}

    private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
    private static final BlockState SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState();
    private static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    public static boolean isVolcanic(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        return path.contains("volcan") || path.contains("yellowstone");
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, AshfallBiomeSource biomeSource, int seaLevel,
            RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (!isVolcanic(biomeSource.getBiomeAtBlock(minX + 8, minZ + 8))) return;

        if (rand.nextInt(4) == 0) {
            tryGeyser(level, biomeSource, minX + 5 + rand.nextInt(6), minZ + 5 + rand.nextInt(6), seaLevel, rand);
        }
        if (rand.nextInt(3) == 0) {
            tryPool(level, biomeSource, minX + 4 + rand.nextInt(8), minZ + 4 + rand.nextInt(8), seaLevel, rand);
        }
    }

    private static boolean flatDry(WorldGenLevel level, int x, int z, int seaLevel, int radius) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        if (y <= seaLevel + 1) return false;
        for (int d = -radius; d <= radius; d += radius) {
            int hx = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + d, z);
            int hz = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z + d);
            if (Math.abs(hx - y) > 2 || Math.abs(hz - y) > 2) return false;
        }
        return !level.getBlockState(new BlockPos(x, y - 1, z)).is(Blocks.WATER);
    }

    private static void tryGeyser(WorldGenLevel level, AshfallBiomeSource biomes, int x, int z, int seaLevel, RandomSource rand) {
        if (!isVolcanic(biomes.getBiomeAtBlock(x, z)) || !flatDry(level, x, z, seaLevel, 4)) return;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z); // first air block above ground
        int h = 6 + rand.nextInt(6);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        // Basalt mound, tapering out from the chimney
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > 4.2) continue;
                int top = y + (r <= 1.5 ? 1 : (r <= 2.7 ? 0 : -1));
                for (int yy = y - 4; yy <= top; yy++) {
                    p.set(x + dx, yy, z + dz);
                    level.setBlock(p, (r <= 2.7 && rand.nextInt(3) == 0) ? CALCITE : (rand.nextInt(4) == 0 ? BASALT : SMOOTH_BASALT), 2);
                }
            }
        }
        // Chimney shaft: soul sand vent at the bottom, water above, calcite walls up to the water line
        for (int yy = y - 4; yy <= y + h; yy++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                p.set(x + d.getStepX(), yy, z + d.getStepZ());
                level.setBlock(p, CALCITE, 2);
                p.set(x + d.getStepX() + d.getClockWise().getStepX(), yy, z + d.getStepZ() + d.getClockWise().getStepZ());
                level.setBlock(p, SMOOTH_BASALT, 2);
            }
            p.set(x, yy, z);
            if (yy == y - 4) {
                level.setBlock(p, Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
            } else if (yy == y - 3) {
                level.setBlock(p, Blocks.SOUL_SAND.defaultBlockState(), 3);
            } else {
                level.setBlock(p, WATER, 3);
            }
        }
    }

    private static void tryPool(WorldGenLevel level, AshfallBiomeSource biomes, int x, int z, int seaLevel, RandomSource rand) {
        if (!isVolcanic(biomes.getBiomeAtBlock(x, z)) || !flatDry(level, x, z, seaLevel, 3)) return;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1; // surface block
        int radius = 2 + rand.nextInt(2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius - 1; dx <= radius + 1; dx++) {
            for (int dz = -radius - 1; dz <= radius + 1; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > radius + 1.2) continue;
                if (r <= radius) {
                    // water at ground level, magma/basalt floor two below; clear anything above
                    p.set(x + dx, y, z + dz);
                    level.setBlock(p, WATER, 2);
                    p.set(x + dx, y - 1, z + dz);
                    level.setBlock(p, r < 1.2 ? Blocks.MAGMA_BLOCK.defaultBlockState() : SMOOTH_BASALT, 2);
                    p.set(x + dx, y + 1, z + dz);
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                } else {
                    // sinter rim, level with the water
                    p.set(x + dx, y, z + dz);
                    level.setBlock(p, rand.nextInt(3) == 0 ? CALCITE : SMOOTH_BASALT, 2);
                }
            }
        }
    }
}
