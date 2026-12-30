package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Life and clutter on and around mountain ranges: alpine meadow plants (tufts, ferns, flowers, dwarf shrubs, moss),
 * and boulders cut from the local rock strata (with snow caps above the snow line). Runs after the biome features, inside
 * the chunk, and only where {@link AshfallMountains#mountainMask} or the height says this is mountain country.
 * The terrain and the rock/snow surface themselves are in {@link AshfallColumns} (shared with SeedGen); this is feature
 * decoration, which LODs do not show.
 */
public final class AshfallMountainLife {

    private AshfallMountainLife() {}

    private static final Block[] ALPINE_FLOWERS = {
            Blocks.CORNFLOWER, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.ALLIUM,
            Blocks.LILY_OF_THE_VALLEY, Blocks.DANDELION, Blocks.BLUE_ORCHID
    };

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, AshfallBiomeSource biomes, int seaLevel, RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int cx = minX + 8;
        int cz = minZ + 8;
        NoiseGenerator noise = biomes.getTerrainNoise();
        float mask = AshfallMountains.mountainMask(noise, cx, cz);
        int centerH = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx, cz);
        if (mask < 0.06f && centerH < seaLevel + 45) return;

        float temp = (float) biomes.climateAt(cx, cz)[0];
        int treeLine = AshfallColumns.treeLine(biomes, cx, cz, seaLevel);
        int snowLine = seaLevel + 84 + Math.round(Math.max(-0.6f, Math.min(0.8f, temp)) * 36.0f);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // boulders: rare, and only on flat open low ground: never on slopes, cliffs or their ledges and tops, summits or snow (AshfallSiteRules)
        if (rand.nextInt(mask > 0.3f ? 8 : 24) == 0) {
            int bx = minX + 4 + rand.nextInt(8);
            int bz = minZ + 4 + rand.nextInt(8);
            int by = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz);
            if (by > seaLevel + 3 && by < snowLine - 12 && by < level.getMaxY() - 12 && AshfallSiteRules.boulderSiteOk(level, bx, by, bz, seaLevel)
                    && isFlat(level, bx, bz, by) && AshfallTrees.isSupported(level, bx, by, bz, 3, pos)
                    && !AshfallTrees.hasTreeNear(level, bx, by, bz, pos) && !AshfallTrees.snowTopNear(level, bx, by, bz, 4, seaLevel, pos)) {
                pos.set(bx, by - 1, bz);
                BlockState ground = level.getBlockState(pos);
                if (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT) || ground.is(Blocks.PODZOL) || ground.is(Blocks.COARSE_DIRT)) {
                    placeBoulder(level, bx, by, bz, seaLevel, rand);
                }
            }
        }

        // alpine meadow plants on the gentle ground between the foothills and the treeline
        int lowLine = seaLevel + 22;
        int attempts = 12 + (mask > 0.25f ? 16 : 0);
        for (int i = 0; i < attempts; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y < lowLine || y > treeLine || y >= level.getMaxY() - 4) continue;
            pos.set(x, y - 1, z);
            BlockState ground = level.getBlockState(pos);
            if (!ground.is(BlockTags.DIRT) || ground.is(Blocks.MYCELIUM) || ground.is(Blocks.MUD)) continue;
            pos.set(x, y, z);
            if (!level.getBlockState(pos).isAir()) continue;

            float f = (y - lowLine) / (float) Math.max(1, treeLine - lowLine); // 0 low .. 1 treeline
            float cluster = noise.noise2(x / 9.0f + 211.0f, z / 9.0f - 77.0f);
            float roll = rand.nextFloat() - (cluster > 0.2f ? 0.08f : 0.0f);
            if (roll < 0.34f) {
                level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), 2);
            } else if (roll < 0.50f) {
                level.setBlock(pos, ALPINE_FLOWERS[rand.nextInt(ALPINE_FLOWERS.length)].defaultBlockState(), 2);
            } else if (roll < 0.60f) {
                level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
            } else if (roll < 0.72f) {
                // dwarf shrub (krummholz): a low bush of persistent leaves, azalea in the warmer ranges
                if (temp > 0.05f && rand.nextBoolean()) {
                    level.setBlock(pos, Blocks.AZALEA.defaultBlockState(), 2);
                } else {
                    BlockState leaves = Blocks.SPRUCE_LEAVES.defaultBlockState()
                            .setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
                    level.setBlock(pos, leaves, 2);
                    if (f < 0.7f && rand.nextInt(3) == 0) {
                        pos.set(x, y + 1, z);
                        if (level.getBlockState(pos).isAir()) level.setBlock(pos, leaves, 2);
                    }
                }
            } else if (roll < 0.80f) {
                // moss patch
                level.setBlock(pos, Blocks.MOSS_CARPET.defaultBlockState(), 2);
                if (rand.nextInt(3) == 0) {
                    pos.set(x, y - 1, z);
                    level.setBlock(pos, Blocks.MOSS_BLOCK.defaultBlockState(), 2);
                }
            } else if (roll < 0.88f && f < 0.75f) {
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir()) {
                    DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), pos, 2);
                }
            }
        }
    }

    /** True when the ground within 3 blocks stays within one block of {@code y}. */
    private static boolean isFlat(WorldGenLevel level, int x, int z, int y) {
        for (int d = -3; d <= 3; d += 3) {
            for (int e = -3; e <= 3; e += 3) {
                if (Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + d, z + e) - y) > 1) return false;
            }
        }
        return true;
    }

    /** A small half-buried boulder of stone, andesite and cobblestone (mossy in the damp lowlands). Stays inside its chunk. */
    private static void placeBoulder(WorldGenLevel level, int cx, int groundY, int cz, int seaLevel, RandomSource rand) {
        float rx = 1.2f + rand.nextFloat() * 1.0f;
        float rz = rx * (0.8f + rand.nextFloat() * 0.4f);
        float ry = rx * (0.6f + rand.nextFloat() * 0.3f);
        int cy = groundY + (int) Math.floor(ry * 0.25f);
        boolean mossy = groundY < seaLevel + 45;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    float d = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry) + (dz * dz) / (rz * rz) + rand.nextFloat() * 0.2f;
                    if (d > 1.0f) continue;
                    p.set(cx + dx, cy + dy, cz + dz);
                    BlockState cur = level.getBlockState(p);
                    if (!cur.getFluidState().isEmpty()) continue;
                    if (!(cur.isAir() || cur.canBeReplaced() || cur.is(BlockTags.DIRT))) continue;
                    int r = rand.nextInt(10);
                    BlockState rock = r < 5 ? Blocks.STONE.defaultBlockState()
                            : (r < 8 ? Blocks.ANDESITE.defaultBlockState()
                            : (mossy ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState()));
                    level.setBlock(p, rock, 2);
                }
            }
        }
    }
}
