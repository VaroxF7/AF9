package com.ashfall.terrain.api;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies terrain height determinism, rock strata determinism, {@link GridSample} parity,
 * and lock-free multi-threaded safety of {@link ITerrainQueryApi} / {@link TerrainQueryRegistry}.
 */
class TerrainQueryApiThreadSafetyTest {

    @Test
    void terrainHeightAndColumnSamplesAreDeterministic() {
        ITerrainQueryApi api = TerrainQueryRegistry.get();
        assertNotNull(api);
        long seed = 13371337L;
        int seaLevel = 63;

        for (int x = -600; x <= 600; x += 75) {
            for (int z = -600; z <= 600; z += 75) {
                int h1 = api.sampleHeight(seed, x, z, seaLevel);
                int h2 = api.sampleHeight(seed, x, z, seaLevel);
                assertEquals(h1, h2, "Height must be deterministic at (" + x + "," + z + ")");

                ColumnSample c1 = api.sampleColumn(seed, x, z, seaLevel);
                ColumnSample c2 = api.sampleColumn(seed, x, z, seaLevel);
                assertEquals(c1, c2, "ColumnSample must be deterministic at (" + x + "," + z + ")");
                assertNotNull(c1.biomeId());
                assertFalseOrNonEmpty(c1.biomeId());
                assertFalseOrNonEmpty(c1.surfaceRockId());
                assertFalseOrNonEmpty(c1.topBlockId());
                assertNotNull(c1.hydrology());

                String rock1 = api.sampleRockLayer(seed, x, 32, z);
                String rock2 = api.sampleRockLayer(seed, x, 32, z);
                assertEquals(rock1, rock2);
                assertEquals("minecraft:deepslate", api.sampleRockLayer(seed, x, -16, z));
            }
        }
    }

    @Test
    void sampleGridMatchesIndividualSampleColumnExactly() {
        ITerrainQueryApi api = TerrainQueryRegistry.get();
        long seed = 9001L;
        int originX = -64;
        int originZ = 32;
        int step = 4;
        int sizeX = 16;
        int sizeZ = 16;
        int seaLevel = 63;

        GridSample grid = api.sampleGrid(seed, originX, originZ, step, sizeX, sizeZ, seaLevel);
        assertEquals(sizeX * sizeZ, grid.totalCells());

        for (int gz = 0; gz < sizeZ; gz++) {
            for (int gx = 0; gx < sizeX; gx++) {
                int wx = originX + gx * step;
                int wz = originZ + gz * step;
                ColumnSample col = api.sampleColumn(seed, wx, wz, seaLevel);
                int idx = grid.index(gx, gz);

                assertEquals(col.surfaceY(), grid.surfaceY()[idx]);
                assertEquals(col.waterSurfaceY(), grid.waterSurfaceY()[idx]);
                assertEquals(col.biomeId(), grid.biomeIds()[idx]);
                assertEquals(col.surfaceRockId(), grid.surfaceRockIds()[idx]);
                assertEquals(col.topBlockId(), grid.topBlockIds()[idx]);
                assertEquals(col.hydrology().kind().code(), grid.hydrologyKinds()[idx]);
                assertEquals(col.hydrology().flowDirIndex(), grid.flowDirs()[idx]);
                assertEquals(col.hydrology().bedY(), grid.hydrologyBedY()[idx]);
                assertEquals(col.hydrology().discharge(), grid.discharge()[idx]);
            }
        }
    }

    @Test
    void concurrentBackgroundQueriesAreThreadSafeAndBitIdentical() throws Exception {
        ITerrainQueryApi api = TerrainQueryRegistry.get();
        long[] seeds = { 101L, 202L, -987654321L };
        int seaLevel = 63;

        // Precompute single-threaded golden reference grids
        List<GridSample> references = new ArrayList<>();
        for (long seed : seeds) {
            references.add(api.sampleGrid(seed, -128, -128, 8, 16, 16, seaLevel));
        }

        // Hammer the API from 8 concurrent background worker threads (simulating ashfall-lod)
        int threads = 8;
        int roundsPerThread = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int tid = t;
                tasks.add(() -> {
                    for (int r = 0; r < roundsPerThread; r++) {
                        int si = (tid + r) % seeds.length;
                        long seed = seeds[si];
                        GridSample ref = references.get(si);
                        GridSample got = api.sampleGrid(seed, -128, -128, 8, 16, 16, seaLevel);

                        for (int i = 0; i < ref.totalCells(); i++) {
                            if (ref.surfaceY()[i] != got.surfaceY()[i]
                                    || ref.waterSurfaceY()[i] != got.waterSurfaceY()[i]
                                    || !ref.biomeIds()[i].equals(got.biomeIds()[i])
                                    || !ref.surfaceRockIds()[i].equals(got.surfaceRockIds()[i])
                                    || ref.hydrologyKinds()[i] != got.hydrologyKinds()[i]
                                    || ref.flowDirs()[i] != got.flowDirs()[i]) {
                                throw new AssertionError("Race/mismatch on thread " + tid + " seed " + seed + " cell " + i);
                            }
                        }
                    }
                    return true;
                });
            }

            List<Future<Boolean>> futures = pool.invokeAll(tasks);
            for (Future<Boolean> f : futures) {
                assertTrue(f.get());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertFalseOrNonEmpty(String s) {
        assertNotNull(s);
        assertTrue(!s.isBlank());
    }
}
