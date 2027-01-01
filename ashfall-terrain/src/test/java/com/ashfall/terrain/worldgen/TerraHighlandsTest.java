package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.config.TerraConfig;

/**
 * The Highland Savanna ({@link TerraHighlands}) that took the place of the Badlands. Janne (2026-12-26) gave a picture and asked for its mountains "1 for 1": the
 * measures here are read off that picture (docs/ashfall_terrain-highland-savanna.md).
 */
class TerraHighlandsTest {
    private static final int SEA = 63, MIN_Y = -96, HEIGHT = 608;
    private static final long SEED = 5807981371709050635L;
    private static final long[] SEEDS = {SEED, 12345L, -42L};
    private static TerraBiomeSource source;
    private static boolean caves;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        caves = TerraConfig.generateCaves;
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(TerraLandmarkShareTest.packBiomes(), true);
    }

    @AfterAll
    static void restore() {
        TerraConfig.generateCaves = caves;
    }

    private static String path(Holder<Biome> b) {
        return b.unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
    }

    /** The height over the sea of every {@code step}th column of the biome in a square (0 elsewhere), row by row. */
    private static int[] heights(int x0, int z0, int n, int step) {
        int[] h = new int[n * n];
        IntStream.range(0, h.length).parallel().forEach(i -> {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            if (TerraHighlands.is(source.getBiomeAtBlock(x, z))) h[i] = Math.max(1, source.heightAt(x, z, SEA) - SEA);
        });
        return h;
    }

    @Test
    void theBadlandsAreGoneAndTheHighlandSavannaIsThere() {
        assertTrue(source.possibleBiomes().stream().noneMatch(b -> path(b).contains("badlands")), "the biome source still knows the Badlands");
        int half = 12_000, step = 96, n = 2 * half / step;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            Map<String, Integer> counts = new TreeMap<>();
            String[] ids = new String[n * n];
            IntStream.range(0, ids.length).parallel().forEach(i -> ids[i] = path(source.getBiomeAtBlock(i % n * step - half, i / n * step - half)));
            int land = 0;
            for (String id : ids) {
                if (id.contains("ocean") || id.contains("river")) continue;
                land++;
                counts.merge(id, 1, Integer::sum);
            }
            double share = 100.0 * counts.getOrDefault("highland_savanna", 0) / land;
            System.out.printf("HIGHLAND seed %d: %.2f%% of the land%n", seed, share);
            assertTrue(counts.keySet().stream().noneMatch(id -> id.contains("badlands")), "Badlands on seed " + seed);
            assertTrue(share > 0.25 && share < 12.0, "share of the land on seed " + seed + ": " + share);
        }
    }

    /** /locate looks 6400 blocks far. */
    @Test
    void locateFindsItNearTheSpawn() {
        int missing = 0;
        for (long seed : new long[] {1L, 2L, 42L, 123456789L, -987654321L, SEED, 777L, 31337L}) {
            source.initForSeed(seed);
            double nearest = Double.MAX_VALUE;
            for (int x = -6400; x <= 6400; x += 64) {
                for (int z = -6400; z <= 6400; z += 64) {
                    double d = Math.hypot(x, z);
                    if (d < nearest && d <= 6400.0 && TerraHighlands.is(source.getBiomeAtBlock(x, z))) nearest = d;
                }
            }
            System.out.println("HIGHLAND locate seed " + seed + ": " + (nearest == Double.MAX_VALUE ? "none" : Math.round(nearest) + " blocks"));
            if (nearest == Double.MAX_VALUE) missing++;
        }
        assertTrue(missing <= 1, missing + " of 8 seeds have no Highland Savanna within 6400 blocks");
    }

    /** In the picture: a massif 290 to 400 blocks wide that stands 70 to 90 blocks over the plateau, which itself lies about 20 over the water. */
    @Test
    void theMassifsHaveTheSizeOfTheOneInThePicture() {
        int step = 24, n = 400;
        List<String> massifs = new ArrayList<>();
        int columns = 0, high = 0, tallest = 0;
        for (long seed : new long[] {SEED, 12345L}) {
            source.initForSeed(seed);
            int x0 = -1_600, z0 = seed == SEED ? -4_800 : 4_800; // where the biome lies at the default biome size
            int[] h = heights(x0, z0, n, step);
            boolean[] seen = new boolean[h.length];
            for (int i = 0; i < h.length; i++) {
                if (h[i] > 0) columns++;
                if (h[i] > 45) high++;
                if (h[i] <= 45 || seen[i]) continue;
                int size = 0, top = 0;
                ArrayDeque<Integer> open = new ArrayDeque<>(List.of(i));
                seen[i] = true;
                while (!open.isEmpty()) {
                    int p = open.poll();
                    size++;
                    top = Math.max(top, h[p]);
                    for (int d = 0; d < 4; d++) {
                        int x = p % n + (d == 0 ? 1 : d == 1 ? -1 : 0), z = p / n + (d == 2 ? 1 : d == 3 ? -1 : 0);
                        if (x < 0 || z < 0 || x >= n || z >= n || seen[z * n + x] || h[z * n + x] <= 45) continue;
                        seen[z * n + x] = true;
                        open.add(z * n + x);
                    }
                }
                double wide = Math.sqrt((double) size * step * step);
                if (wide < 150.0) continue; // an outlier
                tallest = Math.max(tallest, top);
                massifs.add(String.format("%.0f wide %d high at %d %d", wide, top, x0 + i % n * step, z0 + i / n * step));
                assertTrue(top >= 58 && top <= 135, "a massif " + top + " blocks over the sea");
            }
        }
        System.out.println("HIGHLAND " + columns + " columns, " + 100 * high / columns + "% on massifs: " + massifs);
        assertTrue(massifs.size() >= 6, "only " + massifs.size() + " massifs"); // the two sample areas are fixed; a shift of the continents moves one massif over their edge
        assertTrue(high > columns / 20, "hardly any mountain: " + high + " of " + columns);
        assertTrue(tallest >= 85, "the tallest one has " + tallest + " blocks");
    }

    /**
     * Janne on the first version (2026-12-26): "this is far too rugged, and too many blocks just splattered around", and on the second, built of flat plates,
     * that it had to be cleaned up and smoothed and not made square. The lines of a wall run on: few columns stand out of or back from the line of their neighbours, none is a
     * lone pillar or pit, and a column is of the same ground (soil or rock) as the ones beside it. Then it was "just plain", so the walls got ribs and seams back.
     */
    @Test
    void theWallsAreSmooth() {
        source.initForSeed(SEED);
        for (int[] at : new int[][] {{-350, 1_010}, {-12_270, -10_670}}) {
            int n = 220;
            int[] h = new int[n * n];
            boolean[] soil = new boolean[n * n];
            IntStream.range(0, n).parallel().forEach(j -> {
                BlockState[] states = new BlockState[HEIGHT];
                for (int i = 0; i < n; i++) {
                    int x = at[0] + i, z = at[1] + j, y = source.heightAt(x, z, SEA);
                    Holder<Biome> biome = source.getBiomeAtBlock(x, z);
                    if (!TerraHighlands.is(biome)) continue;
                    TerraColumns.buildColumn(source, biome, x, z, MIN_Y, HEIGHT, SEA, states, null);
                    BlockState top = states[y - MIN_Y];
                    h[j * n + i] = y - SEA;
                    soil[j * n + i] = top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.COARSE_DIRT) || top.is(Blocks.DIRT);
                }
            });
            int columns = 0, kinks = 0, pillars = 0, lone = 0;
            for (int j = 1; j < n - 1; j++) {
                for (int i = 1; i < n - 1; i++) {
                    int p = j * n + i, other = 0;
                    if (h[p] < 30) continue;
                    int up = 0, down = 0;
                    for (int q : new int[] {p - 1, p + 1, p - n, p + n}) {
                        if (h[q] < h[p]) up++;
                        if (h[q] > h[p]) down++;
                        if (soil[q] != soil[p]) other++;
                    }
                    columns++;
                    if (Math.abs(2 * h[p] - h[p - 1] - h[p + 1]) >= 4 || Math.abs(2 * h[p] - h[p - n] - h[p + n]) >= 4) kinks++;
                    if (up == 4 || down == 4) pillars++;
                    if (other >= 3) lone++;
                }
            }
            System.out.printf("HIGHLAND at %d %d: %d high columns, %.2f%% kinks, %.2f%% pillars and pits, %.2f%% of another ground than their neighbours%n", at[0], at[1], columns,
                    100.0 * kinks / columns, 100.0 * pillars / columns, 100.0 * lone / columns);
            assertTrue(columns > 10_000, "only " + columns + " high columns");
            assertTrue(kinks < 0.10 * columns, kinks + " of " + columns + " columns break the line of a wall");
            assertTrue(pillars < 0.002 * columns, pillars + " of " + columns + " columns stand alone");
            assertTrue(lone < 0.008 * columns, lone + " of " + columns + " columns are of another ground than their neighbours");
        }
    }

    /** The rock follows the land by half blocks. */
    @Test
    void theRockStepsByHalfABlock() {
        assertEquals(0, TerraHighlandsGround.halfStep(0.1f), "the ground is where the block ends");
        assertEquals(1, TerraHighlandsGround.halfStep(0.4f), "the ground is higher");
        assertEquals(-1, TerraHighlandsGround.halfStep(-0.4f), "the ground is lower");
        assertEquals(0, TerraHighlandsGround.halfStep(-4.0f), "the foundation of a structure");
    }

    /** The rocks are our prefabs in the stone of the massifs, and none of them stands twice within {@link TerraHighlandRocks#APART} blocks, in any seed. */
    @Test
    void noRockStandsTwiceNearby() {
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            List<TerraSandSweptRocks.Rock> rocks = new ArrayList<>();
            for (int cx = -60; cx <= 60; cx++) {
                for (int cz = -60; cz <= 60; cz++) {
                    List<TerraSandSweptRocks.Rock> group = TerraHighlandRocks.rocksOfCell(source, TerraSandSweptRocks.Built.NONE, seed, cx, cz, SEA);
                    for (TerraSandSweptRocks.Rock rock : group) {
                        assertEquals(TerraRockLook.HIGHLAND, rock.look());
                        assertTrue(rock == group.get(0) || TerraHighlandRocks.touch(group.get(0), rock), "a loose rock: " + rock);
                    }
                    rocks.addAll(group);
                }
            }
            System.out.printf("HIGHLAND seed %d: %d rocks, %d kinds%n", seed, rocks.size(), rocks.stream().map(r -> r.prefab().name).distinct().count());
            for (int i = 0; i < rocks.size(); i++) {
                for (int k = 0; k < i; k++) {
                    TerraSandSweptRocks.Rock a = rocks.get(i), b = rocks.get(k);
                    if (a.prefab() == b.prefab()) assertTrue(Math.hypot(a.x() - b.x(), a.z() - b.z()) >= TerraHighlandRocks.APART, a + " and " + b);
                }
            }
        }
        source.initForSeed(SEED);
    }

    /** No grey stone is left on a rock of the Highland Savanna (Janne, 2026-12-26: "the grey boulders are to be removed"). */
    @Test
    void theRocksAreNotGrey() {
        for (net.minecraft.world.level.block.Block grey : List.of(Blocks.STONE, Blocks.TUFF, Blocks.ANDESITE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE_BRICKS)) {
            String now = TerraRockLook.HIGHLAND.dress(grey.defaultBlockState()).toString();
            assertTrue(now.contains("terracotta"), grey + " became " + now);
        }
    }

    /** White beds with dark seams on the walls, grass on tops and ledges, red ground in the basins, and never a bare stone. */
    @Test
    void theGroundIsThatOfThePicture() {
        source.initForSeed(SEED);
        int x0 = -1_000, z0 = 350, n = 170, step = 9;
        Map<String, Integer> walls = new TreeMap<>(), tops = new TreeMap<>(), basins = new TreeMap<>();
        BlockState[] states = new BlockState[HEIGHT];
        for (int i = 0; i < n * n; i++) {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            Holder<Biome> biome = source.getBiomeAtBlock(x, z);
            if (!TerraHighlands.is(biome)) continue;
            TerraColumns.buildColumn(source, biome, x, z, MIN_Y, HEIGHT, SEA, states, null);
            int y = source.heightAt(x, z, SEA);
            if (y <= SEA) continue;
            TerraHighlands.Ground g = TerraHighlands.ground(source, source.getTerrainNoise(), x, z);
            tops.merge(name(states[y - MIN_Y]), 1, Integer::sum);
            if (g.basin > TerraHighlands.FLOOR) basins.merge(name(states[y - MIN_Y]), 1, Integer::sum);
            int low = Math.min(Math.min(source.heightAt(x - 1, z, SEA), source.heightAt(x + 1, z, SEA)), Math.min(source.heightAt(x, z - 1, SEA), source.heightAt(x, z + 1, SEA)));
            if (g.in > 0.0f && y - low >= 2) {
                for (int k = low; k < y; k++) walls.merge(name(states[k - MIN_Y]), 1, Integer::sum);
            }
            for (int k = low + 1; k <= y; k++) assertFalse(states[k - MIN_Y].is(Blocks.STONE), "bare stone at " + x + " " + k + " " + z);
        }
        System.out.println("HIGHLAND walls " + walls + ", tops " + tops + ", basins " + basins);
        assertTrue(share(walls, "white_terracotta") > 0.60, "walls " + walls);
        assertTrue(share(walls, "brown_terracotta") > 0.02 && share(walls, "brown_terracotta") < 0.20, "seams in the walls " + walls);
        assertTrue(share(walls, "light_gray_terracotta") < 0.10, "walls " + walls);
        assertTrue(share(tops, "grass_block") > 0.75, "tops " + tops);
        assertTrue(share(basins, "terracotta") > 0.20 && share(basins, "grass_block") < 0.5, "basins " + basins);
    }

    private static String name(BlockState s) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    private static double share(Map<String, Integer> of, String what) {
        return of.getOrDefault(what, 0) / (double) of.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** The standing rule: land climbs from the sea step by step. No massif at a coast, and none where a river's valley would cut it. */
    @Test
    void noMassifStandsAtTheCoastOrOverARiver() {
        source.initForSeed(SEED);
        int step = 20, n = 480, x0 = -1_600, z0 = -4_800, shore = 0, valley = 0;
        for (int i = 0; i < n * n; i++) {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            if (!TerraHighlands.is(source.getBiomeAtBlock(x, z))) continue;
            int y = source.heightAt(x, z, SEA) - SEA;
            if (source.coastDistanceAt(x, z) < 90.0f) {
                shore++;
                assertTrue(y <= 40, "a cliff of " + y + " blocks at the coast: " + x + " " + z);
            }
            if (TerraRivers.at(source.getTerrainNoise(), source.getContinents(), x, z).bank() < 40.0f) {
                valley++;
                // a plain hill may rise a little higher beside a river; a massif and its apron (the last 60 blocks before the wall) may not
                boolean massif = TerraHighlands.ground(source, source.getTerrainNoise(), x, z).in > -60.0f;
                assertTrue(y <= (massif ? 40 : 60), y + " blocks right over a river: " + x + " " + z);
            }
        }
        assertTrue(shore > 50 && valley > 50, "too few places to tell: " + shore + ", " + valley);
    }

    /** The world and the far view build columns in another order and from other neighbours: the same column is the same whoever asks. */
    @Test
    void theHeightDependsOnThePlaceAlone() {
        source.initForSeed(SEED);
        int[] first = heights(11_000, -8_400, 60, 7);
        TerraBiomeSource other = new TerraBiomeSource(TerraLandmarkShareTest.packBiomes(), true);
        other.initForSeed(SEED);
        for (int i = first.length - 1; i >= 0; i--) {
            if (first[i] > 1) assertEquals(first[i], other.heightAt(11_000 + i % 60 * 7, -8_400 + i / 60 * 7, SEA) - SEA);
        }
    }
}

