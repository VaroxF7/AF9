package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Shrubs and bushes on the green of the Rocky Ridges skerry coast: the soil pockets and meadows between the granite whalebacks carry juniper-like
 * bushes (Dynamic Trees undergrowth where installed, a low shrub of persistent leaves otherwise), berry bushes, ferns and tufts of grass, in drifting
 * thickets with open gaps between them (never an even carpet). Bare rock takes nothing, and the first blocks above the water stay bare, like the
 * trees. Server side decoration only, like the other plant passes (SeedGen shows the ground, not its plants).
 */
public final class TerraRockyRidgesLife {

    private TerraRockyRidgesLife() {}

    private static boolean green(BlockState ground) {
        return ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL) || ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.MOSS_BLOCK);
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (!TerraRockyRidges.is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 8, chunkPos.getMinBlockZ() + 8))
                && !TerraRockyRidges.is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 2, chunkPos.getMinBlockZ() + 2))
                && !TerraRockyRidges.is(biomes.getBiomeAtBlock(chunkPos.getMinBlockX() + 13, chunkPos.getMinBlockZ() + 13))) {
            return; // not near this biome: skip the 60 lookups
        }
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean dt = TerraDynamicTrees.isAvailable();
        for (int i = 0; i < 70; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            if (!TerraRockyRidges.is(biome)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y < seaLevel + 3) continue; // the wash zone stays bare
            p.set(x, y - 1, z);
            BlockState ground = level.getBlockState(p);
            if (!green(ground)) continue;
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;

            // thickets: drifting patches with open gaps between them
            float patch = noise.noise2(x / 19.0f + 733.0f, z / 19.0f - 411.0f) * 0.7f + noise.noise2(x / 6.0f - 29.0f, z / 6.0f + 17.0f) * 0.3f;
            if (rand.nextFloat() > 0.55f + patch * 0.5f) continue;

            double[] climate = biomes.climateAt(x, z);
            float temp = (float) climate[0];
            float rain = (float) climate[1];
            float roll = rand.nextFloat();
            if (roll < 0.55f) {
                // juniper-like bushes and shrubs, more of them in the thick of a thicket
                if (dt) {
                    TerraDynamicTrees.tryPlaceBush(level, chunkPos, biome, x, y, z, ground, temp, rain, rand);
                } else {
                    TerraIslandLife.leafShrub(level, p, x, y, z, temp, rain, rand, minX, minZ);
                }
            } else if (roll < 0.66f && ground.is(Blocks.GRASS_BLOCK)) {
                // bilberry and lingonberry
                BlockState berries = Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2 + rand.nextInt(2));
                if (berries.canSurvive(level, p)) level.setBlock(p, berries, 2);
            } else if (roll < 0.80f) {
                BlockState fern = Blocks.FERN.defaultBlockState();
                if (fern.canSurvive(level, p)) level.setBlock(p, fern, 2);
            } else {
                BlockState grass = Blocks.SHORT_GRASS.defaultBlockState();
                if (grass.canSurvive(level, p)) level.setBlock(p, grass, 2);
            }
        }
    }
}
