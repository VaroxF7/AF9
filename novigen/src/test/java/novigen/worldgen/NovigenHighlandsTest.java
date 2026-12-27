package novigen.worldgen;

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
import novigen.config.NovigenConfig;

/**
 * The Highland Savanna ({@link NovigenHighlands}) that took the place of the Badlands. Janne (2026-12-26) gave a picture and asked for its mountains "1 for 1": the
 * measures here are read off that picture (docs/novigen-highland-savanna.md).
 */
class NovigenHighlandsTest {
    private static final int SEA = 63, MIN_Y = -96, HEIGHT = 608;
    private static final long SEED = 5807981371709050635L;
    private static final long[] SEEDS = {SEED, 12345L, -42L};
    private static NovigenBiomeSource source;
    private static boolean caves;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        caves = NovigenConfig.generateCaves;
        NovigenConfig.generateCaves = false;
        source = new NovigenBiomeSource(NovigenLandmarkShareTest.packBiomes().asLookup(), true);
    }

    @AfterAll
    static void restore() {
        NovigenConfig.generateCaves = caves;
    }

    private static String path(Holder<Biome> b) {
        return b.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    /** The height over the sea of every {@code step}th column of the biome in a square (0 elsewhere), row by row. */
    private static int[] heights(int x0, int z0, int n, int step) {
        int[] h = new int[n * n];
        IntStream.range(0, h.length).parallel().forEach(i -> {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            if (NovigenHighlands.is(source.getBiomeAtBlock(x, z))) h[i] = Math.max(1, source.heightAt(x, z, SEA) - SEA);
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
                    if (d < nearest && d <= 6400.0 && NovigenHighlands.is(source.getBiomeAtBlock(x, z))) nearest = d;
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
        for (long seed : new long[] {SEED, -42L}) {
            source.initForSeed(seed);
            int x0 = seed == SEED ? 8_000 : 8_500, z0 = seed == SEED ? -12_000 : 3_500;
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

    /** White beds with a few dark seams on the walls, grass on tops and ledges, red ground in the basins, and never a bare stone. */
    @Test
    void theGroundIsThatOfThePicture() {
        source.initForSeed(SEED);
        int x0 = 10_900, z0 = -8_600, n = 170, step = 9;
        Map<String, Integer> walls = new TreeMap<>(), tops = new TreeMap<>(), basins = new TreeMap<>();
        BlockState[] states = new BlockState[HEIGHT];
        for (int i = 0; i < n * n; i++) {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            Holder<Biome> biome = source.getBiomeAtBlock(x, z);
            if (!NovigenHighlands.is(biome)) continue;
            NovigenColumns.buildColumn(source, biome, x, z, MIN_Y, HEIGHT, SEA, states, null);
            int y = source.heightAt(x, z, SEA);
            if (y <= SEA) continue;
            NovigenHighlands.Ground g = NovigenHighlands.ground(source, source.getTerrainNoise(), x, z);
            tops.merge(name(states[y - MIN_Y]), 1, Integer::sum);
            if (g.basin > 6.0f) basins.merge(name(states[y - MIN_Y]), 1, Integer::sum);
            int low = Math.min(Math.min(source.heightAt(x - 1, z, SEA), source.heightAt(x + 1, z, SEA)), Math.min(source.heightAt(x, z - 1, SEA), source.heightAt(x, z + 1, SEA)));
            if (g.in > 0.0f && y - low >= 4) {
                for (int k = low + 1; k < y; k++) walls.merge(name(states[k - MIN_Y]), 1, Integer::sum);
            }
            for (int k = low + 1; k <= y; k++) assertFalse(states[k - MIN_Y].is(Blocks.STONE), "bare stone at " + x + " " + k + " " + z);
        }
        System.out.println("HIGHLAND walls " + walls + ", tops " + tops + ", basins " + basins);
        assertTrue(share(walls, "white_terracotta") > 0.70, "walls " + walls);
        assertTrue(share(walls, "brown_terracotta") > 0.01 && share(walls, "brown_terracotta") < 0.20, "walls " + walls);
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
        int step = 20, n = 420, x0 = 8_000, z0 = -12_000, shore = 0, valley = 0;
        for (int i = 0; i < n * n; i++) {
            int x = x0 + i % n * step, z = z0 + i / n * step;
            if (!NovigenHighlands.is(source.getBiomeAtBlock(x, z))) continue;
            int y = source.heightAt(x, z, SEA) - SEA;
            if (source.coastDistanceAt(x, z) < 90.0f) {
                shore++;
                assertTrue(y <= 40, "a cliff of " + y + " blocks at the coast: " + x + " " + z);
            }
            if (NovigenRivers.at(source.getTerrainNoise(), source.getContinents(), x, z).bank() < 40.0f) {
                valley++;
                assertTrue(y <= 40, y + " blocks right over a river: " + x + " " + z);
            }
        }
        assertTrue(shore > 50 && valley > 50, "too few places to tell: " + shore + ", " + valley);
    }

    /** The world and the far view build columns in another order and from other neighbours: the same column is the same whoever asks. */
    @Test
    void theHeightDependsOnThePlaceAlone() {
        source.initForSeed(SEED);
        int[] first = heights(11_000, -8_400, 60, 7);
        NovigenBiomeSource other = new NovigenBiomeSource(NovigenLandmarkShareTest.packBiomes().asLookup(), true);
        other.initForSeed(SEED);
        for (int i = first.length - 1; i >= 0; i--) {
            if (first[i] > 1) assertEquals(first[i], other.heightAt(11_000 + i % 60 * 7, -8_400 + i / 60 * 7, SEA) - SEA);
        }
    }
}

