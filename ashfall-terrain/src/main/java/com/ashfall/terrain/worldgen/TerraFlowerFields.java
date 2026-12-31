package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Noise-patch flower fields, after RTG's DecoFlowersRTG idea (RTG is GPLv3; written fresh here): instead of vanilla's
 * flowers scattered at random, whole meadows share one species, drifting between patches of dandelions, poppies,
 * tulips and so on.
 */
public final class TerraFlowerFields {

    private TerraFlowerFields() {}

    private static final Block[] FLOWERS = {
            Blocks.DANDELION, Blocks.POPPY, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER, Blocks.ALLIUM,
            Blocks.RED_TULIP, Blocks.ORANGE_TULIP, Blocks.WHITE_TULIP, Blocks.PINK_TULIP, Blocks.LILY_OF_THE_VALLEY
    };

    private static final int CELL = 56;

    private static long mix(long a, long b, long seed) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ seed;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    private static boolean flowery(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        if (path.contains("desert") || path.contains("badlands") || path.contains("mesa") || path.contains("snow")
                || path.contains("ice") || path.contains("frozen") || path.contains("ocean") || path.contains("beach")
                || path.contains("river") || path.contains("peak") || path.contains("swamp") || path.contains("jungle")
                || path.equals("hot_springs") // ferns, not flowers
                || path.contains("cave") || path.contains("mushroom") || path.contains("volcan") || path.contains("wasteland")) {
            return false;
        }
        float temp = biome.value().getBaseTemperature();
        float rain = biome.value().getModifiedClimateSettings().downfall();
        return temp >= 0.3f && temp <= 1.1f && rain >= 0.2f;
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomeSource, int seaLevel,
            RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomeSource.getTerrainNoise();
        long seed = level.getSeed();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 28; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            // Drift noise decides where fields are; between them the ground stays plain grass
            float field = noise.noise2(x / 75.0f + 301.0f, z / 75.0f - 211.0f)
                    + noise.noise2(x / 22.0f - 17.0f, z / 22.0f + 61.0f) * 0.25f;
            if (field < 0.22f) continue;
            // Fields are denser near their centres
            if (rand.nextFloat() > Math.min(0.9f, (field - 0.15f) * 1.4f)) continue;

            Holder<Biome> biome = biomeSource.getBiomeAtBlock(x, z);
            if (!flowery(biome)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel) continue;
            p.set(x, y - 1, z);
            if (!level.getBlockState(p).is(Blocks.GRASS_BLOCK)) continue;
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;

            long h = mix(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL), seed);
            Block flower = FLOWERS[(int) ((h >>> 11) % FLOWERS.length)];
            if (rand.nextInt(7) == 0) flower = FLOWERS[rand.nextInt(FLOWERS.length)];
            level.setBlock(p, flower.defaultBlockState(), 2);
        }
    }
}
