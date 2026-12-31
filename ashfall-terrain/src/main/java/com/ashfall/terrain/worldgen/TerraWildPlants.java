package com.ashfall.terrain.worldgen;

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
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Wild land plants after the idea of TerraFirmaCraft's many wild flowers and reeds (own code and textures): buttercup,
 * yarrow, heather, wild lavender, sedge, foxglove, fireweed and cattail. Every species has its own drifting patch
 * noise so they grow in stands, and each picks biomes by temperature, rainfall and name. Server side only.
 */
public final class TerraWildPlants {

    private TerraWildPlants() {}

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
            case BUTTERCUP -> TerraBlocks.BUTTERCUP.get();
            case YARROW -> TerraBlocks.YARROW.get();
            case GOLDENROD -> TerraBlocks.GOLDENROD.get();
            case PRIMROSE -> TerraBlocks.PRIMROSE.get();
            case PULSATILLA -> TerraBlocks.PULSATILLA.get();
            case HEATHER -> TerraBlocks.HEATHER.get();
            case WILD_LAVENDER -> TerraBlocks.WILD_LAVENDER.get();
            case SEDGE -> TerraBlocks.SEDGE.get();
            case FOXGLOVE -> TerraBlocks.FOXGLOVE.get();
            case FIREWEED -> TerraBlocks.FIREWEED.get();
            case CATTAIL -> TerraBlocks.CATTAIL.get();
        };
    }

    private static boolean has(String path, String... words) {
        for (String w : words) if (path.contains(w)) return true;
        return false;
    }

    private static boolean grounded(BlockState b) {
        return b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.PODZOL) || b.is(Blocks.COARSE_DIRT) || b.is(Blocks.DIRT) || b.is(Blocks.ROOTED_DIRT);
    }

    private static boolean suits(Plant plant, String path, float temp, float rain, BlockState ground, boolean waterEdge, boolean forest) {
        if (has(path, "desert", "sand_swept", "highland_savanna", "badlands", "mesa", "ocean", "beach", "peak", "cave", "mushroom", "volcan", "wasteland", "frozen", "ice")) return false;
        boolean wetland = has(path, "swamp", "marsh", "river", "bog", "fen", "mangrove", "wetland");
        switch (plant) {
            case BUTTERCUP:
                return grounded(ground) && temp >= 0.25f && temp <= 1.0f && rain >= 0.3f && !wetland;
            case GOLDENROD:
                return grounded(ground) && temp >= 0.05f && temp <= 0.8f && rain >= 0.25f && !wetland;
            case PRIMROSE:
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= 0.0f && temp <= 0.8f && rain >= 0.35f;
            case PULSATILLA:
                return grounded(ground) && !wetland;
            case YARROW:
                return grounded(ground); // wherever grass grows
            case HEATHER:
                return (grounded(ground) || ground.is(Blocks.PODZOL))
                        && (has(path, "hill", "moor", "heath", "shrub", "taiga", "windswept", "slope", "highland", "plateau", "barren", "rocky_ridges")
                                || (temp < 0.45f && rain < 0.6f))
                        && temp > -0.25f && temp < 0.85f;
            case WILD_LAVENDER:
                return grounded(ground) && !wetland;
            case SEDGE:
                return grounded(ground) || ground.is(Blocks.MUD);
            case FOXGLOVE:
                // Every forest that is not cold: patches under the trees too
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= 0.1f && temp <= 0.95f && rain >= 0.3f
                        && !has(path, "tundra", "glacier", "snow", "frozen", "ice", "peak")
                        && (forest || has(path, "forest", "wood", "taiga", "grove", "pine", "spruce", "birch", "cherry", "blossom", "meadow"));
            case FIREWEED:
                return (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL)) && temp >= 0.05f && temp <= 0.75f && rain >= 0.3f
                        && !has(path, "tundra", "glacier", "snow", "frozen", "ice", "peak")
                        && (forest || has(path, "taiga", "grove", "pine", "spruce", "forest", "wood", "meadow", "slope"));
            case CATTAIL:
                return waterEdge && temp > -0.1f && (grounded(ground) || ground.is(Blocks.MUD) || ground.is(Blocks.CLAY)
                        || ground.is(Blocks.SAND) || ground.is(Blocks.GRAVEL));
            default:
                return false;
        }
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (TerraBlocks.state(TerraBlocks.BUTTERCUP) == null) return; // registry not available (unit tests)
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 48; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Plant plant = PLANTS[rand.nextInt(PLANTS.length)];
            // each species has its own patch pattern
            float ox = 400.0f * (plant.ordinal() + 1);
            float field = noise.noise2(x / 48.0f + ox, z / 48.0f - ox) + noise.noise2(x / 14.0f - ox, z / 14.0f + ox) * 0.25f;
            float need = (plant == Plant.FOXGLOVE || plant == Plant.FIREWEED) ? 0.05f // forest flowers form wide patches
                    : (plant == Plant.WILD_LAVENDER || plant == Plant.YARROW || plant == Plant.SEDGE || plant == Plant.PULSATILLA) ? -0.05f // everywhere grass grows
                    : 0.18f;
            if (field < need) continue;
            if (rand.nextFloat() > Math.min(0.85f, (field - 0.1f) * 1.3f)) continue;

            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            boolean forest = TerraTrees.biomeTreeDensity(biome) >= 0.35f;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel) continue;
            if ((plant == Plant.FOXGLOVE || plant == Plant.FIREWEED) && forest) {
                // under the canopy: walk down through leaves and logs to the forest floor
                int floorY = y;
                for (int dy = 0; dy < 28; dy++) {
                    p.set(x, y - 1 - dy, z);
                    BlockState below = level.getBlockState(p);
                    if (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL)) { floorY = y - dy; break; }
                    if (!(below.isAir() || below.is(net.minecraft.tags.BlockTags.LEAVES) || below.is(net.minecraft.tags.BlockTags.LOGS))) break;
                }
                y = floorY;
            }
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

            String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            double[] climate = biomes.climateAt(x, z);
            if (!suits(plant, path, (float) climate[0], (float) climate[1], ground, waterEdge, forest)) continue;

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

    /**
     * Cattails in the shallows, like BOP's reeds: 1 to 2 blocks of water over sand, mud, clay, gravel or dirt, in rivers, ponds,
     * marsh and lake shores (not in the sea, not in cold biomes), in patches. The lower half is waterlogged.
     */
    public static void populateShallows(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (TerraBlocks.state(TerraBlocks.CATTAIL) == null) return; // registry not available (unit tests)
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 44; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            float field = noise.noise2(x / 36.0f + 1900.0f, z / 36.0f - 1900.0f) + noise.noise2(x / 12.0f + 3.0f, z / 12.0f - 8.0f) * 0.3f;
            if (field < 0.0f) continue;
            int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z); // first free block over the ground
            int depth = seaLevel - floor + 1;
            if (depth < 1 || depth > 2) continue;
            p.set(x, floor, z);
            BlockState lowerOld = level.getBlockState(p);
            if (!lowerOld.is(Blocks.WATER)) continue;
            BlockState bed = level.getBlockState(p.below());
            if (!(bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.DIRT) || bed.is(Blocks.CLAY) || bed.is(Blocks.MUD)
                    || bed.is(Blocks.GRASS_BLOCK) || bed.is(Blocks.COARSE_DIRT))) continue;
            // must touch land within 3 blocks (a bank or an island), so cattails ring shores and do not float mid-sea
            boolean bank = false;
            for (int dx = -3; dx <= 3 && !bank; dx++) {
                for (int dz = -3; dz <= 3 && !bank; dz++) {
                    int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz);
                    if (h > seaLevel + 1) bank = true;
                }
            }
            if (!bank) continue;
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            if (has(path, "ocean", "frozen", "ice", "snow", "glacier", "badlands", "mesa", "desert", "sand_swept", "highland_savanna")) continue;
            double[] climate = biomes.climateAt(x, z);
            if (climate[0] < -0.05) continue;
            boolean wet = has(path, "swamp", "marsh", "river", "bog", "fen", "mangrove", "wetland");
            if (!wet && rand.nextInt(3) != 0) continue; // fewer on plain lakes and ponds
            BlockPos upPos = p.above().immutable();
            BlockState upOld = level.getBlockState(upPos);
            if (!upOld.isAir()) continue; // the top half must stand in air, never fully submerged
            boolean upWater = false;
            BlockState cattail = TerraBlocks.CATTAIL.get().defaultBlockState();
            level.setBlock(p, cattail.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER)
                    .setValue(com.ashfall.terrain.block.CattailBlock.WATERLOGGED, true), 2);
            level.setBlock(upPos, cattail.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)
                    .setValue(com.ashfall.terrain.block.CattailBlock.WATERLOGGED, upWater), 2);
        }
    }
}
