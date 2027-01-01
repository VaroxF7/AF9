package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * A continent is about 10,000 blocks across, and at least 1500 blocks of open sea lie between the outermost islands of any two continents.
 * Maps a large square on a coarse grid with the final archipelago coast, then measures every continent and the shortest way over sea between
 * every two. The small open-sea islands are no continents and do not count.
 */
class ContinentGapTest {

    private static final int HALF = 64_000, STEP = 64, N = 2 * HALF / STEP;

    @Test
    void continentsAreTenThousandBlocksAcrossAndFifteenHundredApart() {
        for (long seed : new long[] { 5807981371709050635L, 42L, 123456789L }) {
            ContinentalNoise cont = new ContinentalNoise(seed);
            NoiseGenerator noise = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
            long[] owner = new long[N * N];
            boolean[] body = new boolean[N * N];
            int[] nearest = new int[N * N]; // nearest land cell, -1 while unknown
            Arrays.fill(nearest, -1);
            IntStream.range(0, N).parallel().forEach(j -> {
                for (int i = 0; i < N; i++) {
                    int x = i * STEP - HALF, z = j * STEP - HALF, k = j * N + i;
                    float value = cont.getContinentValue(x, z);
                    if (value < -600.0f) continue;
                    owner[k] = cont.getContinentSeedCoordinates(x, z);
                    body[k] = value >= 0.0f;
                    float coast = TerraArchipelago.coast(noise, value + TerraTerrain.coastRagged(noise, x, z), x, z, TerraConfig.sparseArchipelagoShare);
                    if (coast >= 0.0f) nearest[k] = k;
                }
            });

            double[] sizes = sizes(owner, body);
            double median = sizes[sizes.length / 2];
            double shortest = shortestGap(owner, nearest);
            System.out.println("CONTINENTGAP seed " + seed + ": " + sizes.length + " continents, " + (int) sizes[0] + " to " + (int) sizes[sizes.length - 1]
                    + " blocks across, median " + (int) median + ", shortest sea between two " + (int) shortest);
            assertTrue(median > 9_000 && median < 11_000, "median continent is " + median + " blocks across (seed " + seed + ")");
            assertTrue(shortest >= 1500, "two continents are only " + shortest + " blocks apart (seed " + seed + ")");
        }
    }

    /** Sorted diameters (of the circle of the same area) of the continents that lie wholly inside the map. */
    private static double[] sizes(long[] owner, boolean[] body) {
        Map<Long, int[]> cells = new HashMap<>();
        for (int k = 0; k < N * N; k++) {
            if (!body[k]) continue;
            int i = k % N, j = k / N;
            int[] c = cells.computeIfAbsent(owner[k], o -> new int[2]);
            c[0]++;
            if (i == 0 || j == 0 || i == N - 1 || j == N - 1) c[1] = 1;
        }
        return cells.values().stream().filter(c -> c[1] == 0).mapToDouble(c -> 2.0 * Math.sqrt(c[0] / Math.PI) * STEP).sorted().toArray();
    }

    /** Spreads the nearest land cell over the sea (two sweeps each way) and compares neighbouring cells that are nearest to different continents. */
    private static double shortestGap(long[] owner, int[] nearest) {
        for (int pass = 0; pass < 2; pass++) {
            for (int j = 0; j < N; j++) {
                for (int i = 0; i < N; i++) {
                    spread(nearest, i, j, i - 1, j);
                    spread(nearest, i, j, i, j - 1);
                    spread(nearest, i, j, i - 1, j - 1);
                    spread(nearest, i, j, i + 1, j - 1);
                }
            }
            for (int j = N - 1; j >= 0; j--) {
                for (int i = N - 1; i >= 0; i--) {
                    spread(nearest, i, j, i + 1, j);
                    spread(nearest, i, j, i, j + 1);
                    spread(nearest, i, j, i + 1, j + 1);
                    spread(nearest, i, j, i - 1, j + 1);
                }
            }
        }
        double shortest = Double.MAX_VALUE;
        for (int j = 0; j < N - 1; j++) {
            for (int i = 0; i < N - 1; i++) {
                int a = nearest[j * N + i];
                for (int b : new int[] { nearest[j * N + i + 1], nearest[(j + 1) * N + i] }) {
                    if (owner[a] != owner[b]) shortest = Math.min(shortest, Math.hypot(a % N - b % N, a / N - b / N) * STEP);
                }
            }
        }
        return shortest;
    }

    private static void spread(int[] nearest, int i, int j, int fromI, int fromJ) {
        if (fromI < 0 || fromJ < 0 || fromI >= N || fromJ >= N) return;
        int land = nearest[fromJ * N + fromI], k = j * N + i;
        if (land >= 0 && (nearest[k] < 0 || distance(land, i, j) < distance(nearest[k], i, j))) nearest[k] = land;
    }

    private static long distance(int land, int i, int j) {
        long dx = land % N - i, dz = land / N - j;
        return dx * dx + dz * dz;
    }
}
