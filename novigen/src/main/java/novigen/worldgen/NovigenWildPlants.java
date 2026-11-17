package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.NovigenBlocks;
import novigen.util.NoiseGenerator;

/**
 * Wild land plants after the idea of TerraFirmaCraft's many wild flowers and reeds (own code and textures): buttercup,
 * yarrow, heather, wild lavender, sedge, foxglove, fireweed and cattail. Every species has its own drifting patch
 * noise so they grow in stands, and each picks biomes by temperature, rainfall and name. Server side only.
 */
public final class NovigenWildPlants {

    private NovigenWildPlants() {}

    private enum Plant {
        BUTTERCUP(false), GOLDENROD(false), PRIMROSE(false), PULSATILLA(false), YARROW(false), HEATHER(false), WILD_LAVENDER(false), SEDGE(false), FOXGLOVE(true), FIREWEED(true), CATTAIL(true);

        final boolean tall;

        Plant(boolean tall) {
            this.tall = tall;
        }
    }

    private static final Plant[] PLANTS = Plant.values();

    private static Block block(Plant p) {
        return switch (p) {
            case BUTTERCUP -> NovigenBlocks.BUTTERCUP.get();
            case YARROW -> NovigenBlocks.YARROW.get();
            case GOLDENROD -> NovigenBlocks.GOLDENROD.get();
            case PRIMROSE -> NovigenBlocks.PRIMROSE.get();
            case PULSATILLA -> NovigenBlocks.PULSATILLA.get();
            case HEATHER -> NovigenBlocks.HEATHER.get();
            case WILD_LAVENDER -> NovigenBlocks.WILD_LAVENDER.get();
            case SEDGE -> NovigenBlocks.SEDGE.get();
            case FOXGLOVE -> NovigenBlocks.FOXGLOVE.get();
            case FIREWEED -> NovigenBlocks.FIREWEED.get();
            case CATTAIL -> NovigenBlocks.CATTAIL.get();
        };
    }

    private static boolean has(String path, String... words) {
        for (String w : words) if (path.contains(w)) return true;
        return false;
    }

    private static boolean grounded(BlockState b) {
        return b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.PODZOL) || b.is(Blocks.COARSE_DIRT) || b.is(Blocks.DIRT) || b.is(Blocks.ROOTED_DIRT);
    }

    private static boolean suits(Plant plant, String path, float temp, float rain, BlockState ground, boolean waterEdge) {
        if (has(path, "desert", "badlands", "mesa", "ocean", "beach", "peak", "cave", "mushroom", "volcan", "wasteland", "frozen", "ice")) return false;
        boolean wetland = has(path, "swamp", "marsh", "river", "bog", "fen", "mangrove", "wetland");
        switch (plant) {
            case BUTTERCUP:
                return grounded(ground) && temp >= 0.25f && temp <= 1.0f && rain >= 0.3f && !wetland;
            case GOLDENROD:
                return grounded(ground) && temp >= 0.05f && temp <= 0.8f && rain >= 0.25f && !wetland;
            case PRIMROSE:
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= 0.0f && temp <= 0.8f && rain >= 0.35f;
            case PULSATILLA:
                return grounded(ground) && temp >= -0.3f && temp <= 0.55f && rain >= 0.1f && rain <= 0.7f && !wetland;
            case YARROW:
                return grounded(ground) && temp >= 0.15f && temp <= 0.95f && rain >= 0.15f && rain <= 0.75f && !wetland;
            case HEATHER:
                return (grounded(ground) || ground.is(Blocks.PODZOL))
                        && (has(path, "hill", "moor", "heath", "shrub", "taiga", "windswept", "slope", "highland", "plateau", "barren")
                                || (temp < 0.45f && rain < 0.6f))
                        && temp > -0.25f && temp < 0.85f;
            case WILD_LAVENDER:
                return grounded(ground) && temp >= 0.6f && rain <= 0.6f && !wetland;
            case SEDGE:
                return (grounded(ground) || ground.is(Blocks.MUD)) && temp > -0.1f && (wetland || rain >= 0.65f || waterEdge);
            case FOXGLOVE:
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= 0.0f && temp <= 0.9f && rain >= 0.3f
                        && has(path, "forest", "wood", "taiga", "grove", "pine", "spruce", "birch", "cherry", "blossom", "meadow");
            case FIREWEED:
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= -0.3f && temp <= 0.5f && rain >= 0.25f
                        && has(path, "taiga", "grove", "pine", "spruce", "forest", "meadow", "plains", "slope", "tundra");
            case CATTAIL:
                return waterEdge && temp > -0.1f && (grounded(ground) || ground.is(Blocks.MUD) || ground.is(Blocks.CLAY)
                        || ground.is(Blocks.SAND) || ground.is(Blocks.GRAVEL));
            default:
                return false;
        }
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (NovigenBlocks.state(NovigenBlocks.BUTTERCUP) == null) return; // registry not available (unit tests)
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 36; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Plant plant = PLANTS[rand.nextInt(PLANTS.length)];
            // each species has its own patch pattern
            float ox = 400.0f * (plant.ordinal() + 1);
            float field = noise.noise2(x / 48.0f + ox, z / 48.0f - ox) + noise.noise2(x / 14.0f - ox, z / 14.0f + ox) * 0.25f;
            if (field < 0.18f) continue;
            if (rand.nextFloat() > Math.min(0.85f, (field - 0.1f) * 1.3f)) continue;

            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel) continue;
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;
            if (plant.tall && !level.getBlockState(p.above()).isAir()) continue;
            p.set(x, y - 1, z);
            BlockState ground = level.getBlockState(p);

            boolean waterEdge = false;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int r = 1; r <= 2 && !waterEdge; r++) {
                    if (level.getFluidState(p.relative(d, r)).is(FluidTags.WATER)) waterEdge = true;
                }
            }
            if (plant == Plant.CATTAIL && !waterEdge) continue;

            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
            double[] climate = biomes.climateAt(x, z);
            if (!suits(plant, path, (float) climate[0], (float) climate[1], ground, waterEdge)) continue;

            p.set(x, y, z);
            BlockState state = block(plant).defaultBlockState();
            if (!state.canSurvive(level, p)) continue;
            if (plant.tall) {
                level.setBlock(p, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
                level.setBlock(p.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
            } else {
                level.setBlock(p, state, 2);
            }
        }
    }
}
