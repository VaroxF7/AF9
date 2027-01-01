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
 * Runs after the biome features, inside
 * the chunk, and only where {@link TerraMountains#mountainMask} or the height says this is mountain country.
 * The terrain and the rock/snow surface themselves are in {@link TerraColumns} (shared with SeedGen); this is feature
 * decoration, which LODs do not show.
 */
public final class TerraMountainLife {

    private TerraMountainLife() {}

    private static final Block[] ALPINE_FLOWERS = {
            Blocks.CORNFLOWER, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.ALLIUM,
            Blocks.LILY_OF_THE_VALLEY, Blocks.DANDELION, Blocks.BLUE_ORCHID
    };

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int cx = minX + 8;
        int cz = minZ + 8;
        NoiseGenerator noise = biomes.getTerrainNoise();
        float mask = TerraMountains.mountainMask(noise, cx, cz);
        int centerH = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx, cz);
        if (mask < 0.06f && centerH < seaLevel + 45) return;

        float temp = (float) biomes.climateAt(cx, cz)[0];
        float rain = (float) biomes.climateAt(cx, cz)[1];
        int treeLine = TerraColumns.treeLine(biomes, cx, cz, seaLevel);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // alpine meadow plants on the gentle ground between the foothills and the treeline
        int lowLine = seaLevel + 22;
        int attempts = 12 + (mask > 0.25f ? 16 : 0);
        for (int i = 0; i < attempts; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y < lowLine || y > treeLine || y >= (level.getMaxY() + 1) - 4) continue;
            pos.set(x, y - 1, z);
            BlockState ground = level.getBlockState(pos);
            if (!ground.is(BlockTags.SUBSTRATE_OVERWORLD) || ground.is(Blocks.MYCELIUM) || ground.is(Blocks.MUD)) continue;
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
                } else if (TerraDynamicTrees.isAvailable()) {
                    // a Dynamic Trees bush: a loose leaf block with no branch under it reads as a stray leaf
                    TerraDynamicTrees.tryPlaceBush(level, chunkPos, biomes.getBiomeAtBlock(x, z), x, y, z, ground, temp, rain, rand);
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
}
