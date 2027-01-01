package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Ground cover for archipelago islands and the grassy islets in the shallows.
 *
 * <p>Those islands are land that does not belong to a continent. The biome layer gives them a land biome by climate (or, on the
 * small shoals, an ocean biome), and the vanilla / Biomes O' Plenty feature pipeline then left their grass bare. This pass puts
 * the cover on directly, like {@link TerraForestFloor} does for forests, so it never depends on which biome features ran:
 * short and tall grass, ferns, wild flowers and TFC-style plants, berry bushes, low leaf shrubs, and Dynamic Trees bushes and
 * shrubs when Dynamic Trees is installed. Cover grows in drifting patches (never an even carpet), thicker in wet climates and
 * thinner and drier in hot ones. Server side only.
 */
public final class TerraIslandLife {

    private TerraIslandLife() {}

    /**
     * True when this column belongs to an archipelago island and not to a continent. The same test the terrain uses to give
     * islands their own hills (see {@code TerraTerrain.islandHillWeight}), so the two always agree. With mega archipelago
     * continents that weight fades in over a band of the continent's edge; there the cover is dithered by fine noise in the same
     * proportion, so it thins out across the band and never stops at a line.
     */
    public static boolean isIslandColumn(TerraBiomeSource biomes, int wx, int wz) {
        if (!biomes.isContinental()) return false;
        ContinentalNoise continents = biomes.getContinents();
        if (continents == null) return false;
        NoiseGenerator noise = biomes.getTerrainNoise();
        float continent = continents.getValue(wx + TerraConfig.landmassOffsetX, wz + TerraConfig.landmassOffsetZ);
        float weight = TerraTerrain.islandHillWeight(continent + TerraTerrain.coastRagged(noise, wx, wz));
        if (weight <= 0.0f) return false;
        if (weight >= 1.0f) return true;
        return weight > noise.noise2(wx / 3.7f + 151.0f, wz / 3.7f - 419.0f) * 0.5f + 0.5f;
    }

    /** Island land: a column of an archipelago island, or the land of a shoal islet (an ocean biome standing above the water). */
    public static boolean isIslandLand(TerraBiomeSource biomes, Holder<Biome> biome, int wx, int wz) {
        return !biomes.inAcidicPlain(wx, wz) && (biome.is(BiomeTags.IS_OCEAN) || isIslandColumn(biomes, wx, wz)); // the Acidic Plain has only birds, from its biome
    }

    private static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.DIRT) || s.is(Blocks.ROOTED_DIRT);
    }

    private static boolean has(String path, String... words) {
        for (String w : words) if (path.contains(w)) return true;
        return false;
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel, RandomSource rand) {
        if (TerraBlocks.state(TerraBlocks.BUTTERCUP) == null) return; // registry not available (unit tests)
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        // quick exit for the (many) chunks with no island in them
        boolean any = false;
        for (int sx = 0; sx <= 15 && !any; sx += 5) {
            for (int sz = 0; sz <= 15 && !any; sz += 5) {
                any = isIslandColumn(biomes, minX + sx, minZ + sz) || biomes.getBiomeAtBlock(minX + sx, minZ + sz).is(BiomeTags.IS_OCEAN);
            }
        }
        if (!any) return;

        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean dt = TerraDynamicTrees.isAvailable();

        for (int i = 0; i < 150; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            if (!isIslandLand(biomes, biome, x, z)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 1 || y >= (level.getMaxY() + 1) - 4) continue;
            p.set(x, y - 1, z);
            BlockState ground = level.getBlockState(p);
            if (!soil(ground)) continue;
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;

            String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            if (has(path, "desert", "badlands", "mesa", "snow", "frozen", "ice", "glacier", "volcan", "wasteland")) continue;
            double[] climate = biomes.climateAt(x, z);
            float temp = (float) climate[0];
            float rain = (float) climate[1];
            if (temp < -0.4f) continue; // the polar islands stay bare and snowy
            boolean hot = temp > 0.55f;
            boolean dry = rain < 0.0f;

            // drifting patches: bare-ish gaps between thick stands
            float patch = noise.noise2(x / 21.0f + 611.0f, z / 21.0f - 307.0f) * 0.7f + noise.noise2(x / 7.0f - 13.0f, z / 7.0f + 29.0f) * 0.3f;
            float cover = 0.78f + patch * 0.35f - (dry ? 0.2f : 0.0f) - (hot && dry ? 0.2f : 0.0f);
            if (rand.nextFloat() > cover) continue;

            float roll = rand.nextFloat();
            if (roll < 0.34f) {
                place(level, p, Blocks.SHORT_GRASS);
            } else if (roll < 0.50f) {
                tall(level, p, Blocks.TALL_GRASS);
            } else if (roll < 0.58f) {
                place(level, p, temp < 0.5f && rain > 0.0f ? Blocks.FERN : Blocks.SHORT_GRASS);
            } else if (roll < 0.62f && rain > 0.1f && temp < 0.7f) {
                tall(level, p, Blocks.LARGE_FERN);
            } else if (roll < 0.74f) {
                wildPlant(level, p, noise, x, z, temp, rain, rand);
            } else if (roll < 0.80f) {
                // flowers in thicker patches only
                if (patch > 0.0f) place(level, p, FLOWERS[rand.nextInt(FLOWERS.length)]);
                else place(level, p, Blocks.SHORT_GRASS);
            } else if (roll < 0.83f && ground.is(Blocks.GRASS_BLOCK) && !hot) {
                place(level, p, Blocks.SWEET_BERRY_BUSH, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2 + rand.nextInt(2)));
            } else if (roll < 0.93f) {
                // shrubs and bushes: Dynamic Trees bushes where installed (when one does not fit nothing is placed: a leaf block with no
                // branch under it reads as a stray leaf), a leaf shrub otherwise
                if (dt) {
                    TerraDynamicTrees.tryPlaceBush(level, chunkPos, biome, x, y, z, ground, temp, rain, rand);
                } else {
                    leafShrub(level, p, x, y, z, temp, rain, rand, minX, minZ);
                }
            } else {
                place(level, p, Blocks.SHORT_GRASS);
            }
        }
    }

    private static final Block[] FLOWERS = {
            Blocks.DANDELION, Blocks.POPPY, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.RED_TULIP,
            Blocks.PINK_TULIP, Blocks.LILY_OF_THE_VALLEY
    };

    private static void place(WorldGenLevel level, BlockPos pos, Block plant) {
        place(level, pos, plant, plant.defaultBlockState());
    }

    private static void place(WorldGenLevel level, BlockPos pos, Block plant, BlockState state) {
        if (level.getBlockState(pos).isAir() && state.canSurvive(level, pos)) level.setBlock(pos, state, 2);
    }

    private static void tall(WorldGenLevel level, BlockPos pos, Block plant) {
        BlockState s = plant.defaultBlockState();
        if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir() || !s.canSurvive(level, pos)) return;
        level.setBlock(pos, s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(pos.above(), s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
    }

    private static void wildPlant(WorldGenLevel level, BlockPos pos, NoiseGenerator noise, int x, int z, float temp, float rain, RandomSource rand) {
        Block[] pool = temp < 0.2f
                ? new Block[] { TerraBlocks.HEATHER.get(), TerraBlocks.SEDGE.get(), TerraBlocks.YARROW.get(), TerraBlocks.PULSATILLA.get() }
                : rain < 0.1f
                        ? new Block[] { TerraBlocks.WILD_LAVENDER.get(), TerraBlocks.YARROW.get(), TerraBlocks.GOLDENROD.get(), TerraBlocks.SEDGE.get() }
                        : new Block[] { TerraBlocks.BUTTERCUP.get(), TerraBlocks.PRIMROSE.get(), TerraBlocks.GOLDENROD.get(), TerraBlocks.YARROW.get(), TerraBlocks.SEDGE.get() };
        // one species per stand, so they read as patches
        int k = (int) Math.floor((noise.noise2(x / 30.0f + 83.0f, z / 30.0f - 59.0f) * 0.5f + 0.5f) * pool.length * 0.999f);
        place(level, pos, pool[Math.max(0, Math.min(pool.length - 1, k))]);
    }

    /** A low shrub of persistent leaves: one block, sometimes two high with a few more around it, inside this chunk. */
    static void leafShrub(WorldGenLevel level, BlockPos pos, int x, int y, int z, float temp, float rain, RandomSource rand, int minX, int minZ) {
        Block leaves = temp < 0.2f ? Blocks.SPRUCE_LEAVES : (temp > 0.7f && rain > 0.4f ? Blocks.JUNGLE_LEAVES : (temp > 0.45f && rain < 0.1f ? Blocks.ACACIA_LEAVES : Blocks.OAK_LEAVES));
        BlockState l = leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
        int[][] offs = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] o : offs) {
            if ((o[0] != 0 || o[1] != 0) && rand.nextInt(3) != 0) continue;
            int qx = x + o[0];
            int qz = z + o[1];
            if (qx < minX || qx > minX + 15 || qz < minZ || qz > minZ + 15) continue;
            BlockPos q = new BlockPos(qx, y, qz);
            if (!level.getBlockState(q).isAir() || !soil(level.getBlockState(q.below()))) continue;
            level.setBlock(q, l, 2);
            if (o[0] == 0 && o[1] == 0 && rand.nextBoolean() && level.getBlockState(q.above()).isAir()) level.setBlock(q.above(), l, 2);
        }
    }
}
