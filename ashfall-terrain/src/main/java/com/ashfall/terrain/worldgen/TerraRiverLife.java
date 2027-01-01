package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Life along rivers: seagrass in shallow beds and lily pads on slow
 * warm water. Cold rivers stay bare. Sugar cane stands in the shallows ({@link TerraReeds}), not on the banks. Server-side decoration only (the far LODs do not draw plants).
 */
public final class TerraRiverLife {

    private TerraRiverLife() {}

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 40; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            if (TerraTerrain.mountainMask(noise, x, z) >= 0.25f) continue;
            float t = TerraRivers.at(noise, biomes.getContinents(), x, z).edgeT();
            if (t >= 2.4f) continue;

            double[] climate = biomes.climateAt(x, z);
            float temp = (float) climate[0];
            if (temp < -0.12f) continue; // cold rivers: bare gravel and ice

            int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z); // first free y above the ground
            int ground = floor - 1;
            if (ground < seaLevel - 3 || ground > seaLevel + 3) continue;

            if (ground < seaLevel) {
                // under the water
                int depth = seaLevel - ground;
                pos.set(x, floor, z);
                if (depth <= 2 && level.getBlockState(pos).is(Blocks.WATER) && rand.nextInt(3) == 0) {
                    BlockState bed = level.getBlockState(pos.below());
                    if (bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.CLAY) || bed.is(Blocks.MUD) || bed.is(Blocks.DIRT)) {
                        level.setBlock(pos, Blocks.SEAGRASS.defaultBlockState(), 2);
                    }
                }
                // lily pads are placed in patches by TerraWaterLife
            }
        }
    }
}
