package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.util.NoiseGenerator;

/**
 * Life along rivers: reeds (sugar cane) on warm and temperate banks, seagrass in shallow beds and lily pads on slow
 * warm water. Cold rivers stay bare. Server-side decoration only (the far LODs do not draw plants).
 */
public final class NovigenRiverLife {

    private NovigenRiverLife() {}

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 40; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            if (NovigenTerrain.mountainMask(noise, x, z) >= 0.25f) continue;
            float t = NovigenTerrain.riverEdgeT(noise, x, z);
            if (t >= 2.4f) continue;

            double[] climate = biomes.climateAt(x, z);
            float temp = (float) climate[0];
            float rain = (float) climate[1];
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
                // lily pads on warm, wetter, shallow water
                if (temp > 0.05f && rain > 0.0f && depth <= 3 && rand.nextInt(5) == 0) {
                    pos.set(x, seaLevel, z);
                    BlockPos above = pos.above();
                    if (level.getBlockState(pos).is(Blocks.WATER) && level.getBlockState(above).isAir()) {
                        level.setBlock(above, Blocks.LILY_PAD.defaultBlockState(), 2);
                    }
                }
            } else if (t < 2.2f && rand.nextInt(2) == 0) {
                // bank: reeds beside the water
                pos.set(x, floor, z);
                BlockPos below = pos.below();
                BlockState base = level.getBlockState(below);
                boolean wetEdge = false;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (level.getFluidState(below.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) {
                        wetEdge = true;
                        break;
                    }
                }
                if (!wetEdge || !level.getBlockState(pos).isAir()) continue;
                if (base.is(Blocks.SAND) || base.is(Blocks.RED_SAND) || base.is(Blocks.DIRT) || base.is(Blocks.GRASS_BLOCK)
                        || base.is(Blocks.COARSE_DIRT) || base.is(Blocks.PODZOL) || base.is(Blocks.MUD) || base.is(Blocks.CLAY)) {
                    int height = 1 + rand.nextInt(3);
                    for (int h = 0; h < height; h++) {
                        BlockPos p = pos.above(h);
                        if (!level.getBlockState(p).isAir()) break;
                        if (h == 0 && !Blocks.SUGAR_CANE.defaultBlockState().canSurvive(level, p)) break;
                        level.setBlock(p, Blocks.SUGAR_CANE.defaultBlockState(), 2);
                    }
                }
            }
        }
    }
}
