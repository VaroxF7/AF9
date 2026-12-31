package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Populates forest floors with lush undergrowth (grass, tall grass, ferns, large ferns, woodland flowers,
 * mushrooms, and berry bushes) so forests never have bare ground even when upstream features skip or sparse out.
 */
public final class TerraForestFloor {

    private TerraForestFloor() {}

    private static final Block[] WOODLAND_FLOWERS = {
            Blocks.DANDELION,
            Blocks.POPPY,
            Blocks.LILY_OF_THE_VALLEY,
            Blocks.OXEYE_DAISY,
            Blocks.AZURE_BLUET,
            Blocks.ALLIUM,
            Blocks.CORNFLOWER
    };

    public static void populateChunk(
            WorldGenLevel level,
            ChunkPos chunkPos,
            TerraBiomeSource biomeSource,
            int seaLevel,
            RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        Holder<Biome> centerBiome = biomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
        float density = TerraTrees.biomeTreeDensity(centerBiome);
        if (density < 0.15f) {
            return;
        }

        String id = centerBiome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        if (id.contains("snow") || id.contains("frozen") || id.contains("ice") || id.contains("glacier")) {
            return;
        }

        boolean isTaiga = centerBiome.is(BiomeTags.IS_TAIGA)
                || id.contains("taiga") || id.contains("pine") || id.contains("spruce") || id.contains("redwood") || TerraHotSprings.is(centerBiome);
        boolean isDark = centerBiome.is(Biomes.DARK_FOREST) || id.contains("dark_") || id.contains("ominous");
        boolean isJungle = centerBiome.is(BiomeTags.IS_JUNGLE) || id.contains("jungle") || id.contains("rainforest");

        NoiseGenerator noise = biomeSource.getTerrainNoise();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();

        boolean hotSprings = TerraHotSprings.is(centerBiome); // a thick floor of ferns
        int attempts = Math.round((28 + density * 44.0f) * (hotSprings ? 1.5f : 1.0f));
        for (int i = 0; i < attempts; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel || y >= (level.getMaxY() + 1) - 3) {
                continue;
            }

            pos.set(x, y - 1, z);
            BlockState ground = level.getBlockState(pos);
            if (!isUndergrowthGround(ground)) {
                continue;
            }

            pos.set(x, y, z);
            if (!level.getBlockState(pos).isAir()) {
                continue;
            }

            float patch = noise.noise2(x / 28.0f + 19.0f, z / 28.0f - 43.0f);
            float roll = rand.nextFloat();
            if (hotSprings && roll >= 0.60f) roll = (roll - 0.60f) * 1.2f;

            if (isTaiga) {
                if (roll < 0.34f) {
                    level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
                } else if (roll < 0.44f) {
                    above.set(x, y + 1, z);
                    if (level.getBlockState(above).isAir()) {
                        DoublePlantBlock.placeAt(level, Blocks.LARGE_FERN.defaultBlockState(), pos, 2);
                    }
                } else if (roll < 0.78f) {
                    level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                } else if (roll < 0.84f && ground.is(Blocks.GRASS_BLOCK)) {
                    level.setBlock(pos, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2 + rand.nextInt(2)), 2);
                } else if (roll < 0.90f) {
                    level.setBlock(pos, (rand.nextBoolean() ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM).defaultBlockState(), 2);
                } else if (patch > 0.15f) {
                    level.setBlock(pos, Blocks.LILY_OF_THE_VALLEY.defaultBlockState(), 2);
                }
            } else if (isDark) {
                if (roll < 0.42f) {
                    level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                } else if (roll < 0.58f) {
                    level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
                } else if (roll < 0.72f) {
                    level.setBlock(pos, (rand.nextInt(3) == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM).defaultBlockState(), 2);
                } else if (roll < 0.84f) {
                    above.set(x, y + 1, z);
                    if (level.getBlockState(above).isAir()) {
                        DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), pos, 2);
                    }
                } else if (patch > 0.10f) {
                    level.setBlock(pos, Blocks.LILY_OF_THE_VALLEY.defaultBlockState(), 2);
                }
            } else if (isJungle) {
                if (roll < 0.45f) {
                    level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
                } else if (roll < 0.65f) {
                    above.set(x, y + 1, z);
                    if (level.getBlockState(above).isAir()) {
                        DoublePlantBlock.placeAt(level, Blocks.LARGE_FERN.defaultBlockState(), pos, 2);
                    }
                } else {
                    level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                }
            } else {
                // Temperate deciduous / birch / mixed forests
                if (roll < 0.55f) {
                    level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                } else if (roll < 0.70f) {
                    above.set(x, y + 1, z);
                    if (level.getBlockState(above).isAir()) {
                        DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), pos, 2);
                    }
                } else if (roll < 0.80f) {
                    level.setBlock(pos, Blocks.FERN.defaultBlockState(), 2);
                } else if (roll < 0.94f && patch > -0.15f) {
                    Block flower = WOODLAND_FLOWERS[rand.nextInt(WOODLAND_FLOWERS.length)];
                    level.setBlock(pos, flower.defaultBlockState(), 2);
                } else if (roll < 0.98f) {
                    level.setBlock(pos, Blocks.BROWN_MUSHROOM.defaultBlockState(), 2);
                }
            }
        }
    }

    private static boolean isUndergrowthGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.MOSS_BLOCK);
    }
}
