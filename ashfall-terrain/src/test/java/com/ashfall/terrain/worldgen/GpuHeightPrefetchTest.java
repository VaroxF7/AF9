package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuDevice;

/**
 * What a SeedGen fill does: worker threads opt in with {@code useGpuHeightOnThisThread}, prefetch the area of their tile and then ask {@code heightAt}
 * column by column, while the {@code gpuHeight} setting stays off. Every answer must equal {@code computeHeight}, with several threads on the same
 * tiles at once, and the GPU must really have computed the tiles. Skipped without a GPU ({@code -Dterra.gpu.required=true} makes that a failure).
 */
class GpuHeightPrefetchTest {

    private static final int SEA = 63;
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
    }

    @Test
    void workerThreadsGetExactHeightsFromGpuTiles() throws Exception {
        GpuDevice probe = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && probe == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(probe != null, "no OpenCL GPU on this machine");
        probe.close();
        TerraConfig.gpuHeight = false;
        source.initForSeed(5807981371709050635L);
        GpuHeightService.clear();
        int before = GpuHeightService.tilesComputed();
        // build the GPU backend on this (long lived) thread first: the OpenCL runtime of the cloud sandbox (pocl) crashes the JVM when a device is closed
        // by a thread other than the one that opened it after that thread has ended, and the pool threads below end with this test
        TerraBiomeSource.useGpuHeightOnThisThread(true);
        source.prefetchGpuHeights(0, 0, 1, 1, SEA);
        TerraBiomeSource.useGpuHeightOnThisThread(false);
        int before2 = GpuHeightService.tilesComputed();
        AtomicLong columns = new AtomicLong(), mismatches = new AtomicLong();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> jobs = new ArrayList<>();
            // 128 wide tiles, two neighbours per 256 tile, so threads meet on the same GPU tile
            for (int tz = 0; tz < 2; tz++) {
                for (int tx = 0; tx < 4; tx++) {
                    final int originX = 1000 + tx * 128, originZ = 1000 + tz * 128; // the middle of a continent, no sea island near
                    jobs.add(pool.submit(() -> {
                        TerraBiomeSource.useGpuHeightOnThisThread(true);
                        try {
                            source.prefetchGpuHeights(originX - 1, originZ - 1, 130, 130, SEA);
                            for (int dz = -1; dz <= 128; dz++) {
                                for (int dx = -1; dx <= 128; dx++) {
                                    int wx = originX + dx, wz = originZ + dz;
                                    int got = source.heightAt(wx, wz, SEA);
                                    double[] climate = source.climateAt(wx, wz);
                                    int want = TerraTerrain.computeHeight(source.getTerrainNoise(), source.getContinents(), wx, wz, SEA, source.flatness(wx, wz),
                                            source.lowland(wx, wz), source.flooded(wx, wz), source.terraced(wx, wz), source.dunes(wx, wz), climate[0], climate[1]);
                                    columns.incrementAndGet();
                                    if (got != want && mismatches.getAndIncrement() < 5) System.out.println("mismatch at (" + wx + "," + wz + "): heightAt=" + got + " computeHeight=" + want);
                                }
                            }
                        } finally {
                            TerraBiomeSource.useGpuHeightOnThisThread(false);
                        }
                        return null;
                    }));
                }
            }
            for (Future<?> f : jobs) f.get();
        } finally {
            pool.shutdownNow();
        }
        int tiles = GpuHeightService.tilesComputed() - before2;
        System.out.println("PREFETCH columns " + columns.get() + ": mismatches " + mismatches.get() + ", GPU tiles computed " + tiles);
        assertFalse(GpuHeightService.hasFailed(), "the GPU path gave up during the test");
        assertTrue(tiles >= 4, "the GPU computed too few tiles, the test proves nothing: " + tiles);
        assertEquals(0L, mismatches.get(), "heightAt on an opted-in thread differs from computeHeight");
        assertFalse(TerraConfig.gpuHeight, "the setting itself stays off");
    }
}
