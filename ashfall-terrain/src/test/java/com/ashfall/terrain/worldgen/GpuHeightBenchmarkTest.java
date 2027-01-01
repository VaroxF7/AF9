package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuDevice;
import com.ashfall.terrain.gpu.GpuHeightTile;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Speed of the whole GPU height against computeHeight on all CPU threads, per tile size. Reports three numbers per size: the GPU call (upload, kernel,
 * readback), the CPU work the GPU path still needs (the raw continent value of every column and the continent grid) and the CPU computeHeight on all
 * threads. Opt-in: {@code -Dterra.gpu.bench=true}; needs a GPU. The heights must also match, so a fast wrong kernel cannot pass.
 */
class GpuHeightBenchmarkTest {

    private static final int MARGIN = 64;

    @Test
    void heightTileSpeed() {
        assumeTrue(Boolean.getBoolean("com.ashfall.terrain.gpu.bench"), "benchmark only with -Dterra.gpu.bench=true");
        GpuDevice gpu = GpuDevice.open();
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            final int sea = 63;
            long seed = 42L;
            OpenSimplexNoise n = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
            ContinentalNoise continents = new ContinentalNoise(seed);
            int offX = TerraConfig.landmassOffsetX, offZ = TerraConfig.landmassOffsetZ;
            // a tile origin on land with relief: the first coarse position whose mountains are strong
            int ox = 1000, oz = 1000;
            search:
            for (int x = -24000; x <= 24000; x += 512) {
                for (int z = -24000; z <= 24000; z += 512) {
                    float coast = TerraTerrain.effectiveCoast(n, TerraTerrain.continentValue(continents, x + offX, z + offZ), x, z);
                    if (TerraMountains.mountainMask(n, x, z) * TerraTerrain.coastFade(n, x, z, coast) > 0.5f) {
                        ox = x;
                        oz = z;
                        break search;
                    }
                }
            }
            System.out.println("BENCH tile origin " + ox + "," + oz);
            try (GpuHeightTile kernel = new GpuHeightTile(gpu, n, TerraGpuConfig.kernelDefines(true))) {
                for (int width : new int[] { 256, 512, 1024 }) {
                    int count = width * width;
                    final int w = width, tx = ox, tz = oz;
                    float[] flats = new float[count], lows = new float[count], floods = new float[count], temps = new float[count], rains = new float[count], raws = new float[count];
                    Random r = new Random(width);
                    for (int i = 0; i < count; i++) {
                        flats[i] = r.nextFloat() < 0.3f ? 0.0f : r.nextFloat();
                        lows[i] = r.nextFloat() < 0.8f ? 0.0f : r.nextFloat();
                        floods[i] = r.nextFloat() < 0.9f ? 0.0f : r.nextFloat();
                        temps[i] = (float) (r.nextDouble() * 1.6 - 0.7);
                        rains[i] = (float) (r.nextDouble() * 1.6 - 0.8);
                    }
                    // CPU work the GPU path still needs: raw continent value per column (all threads) and the grid
                    long prepNs = Long.MAX_VALUE;
                    int gx0 = Math.floorDiv(tx + offX - MARGIN, 16), gz0 = Math.floorDiv(tz + offZ - MARGIN, 16);
                    int gx1 = Math.floorDiv(tx + w + offX + MARGIN, 16) + 1, gz1 = Math.floorDiv(tz + w + offZ + MARGIN, 16) + 1;
                    int gridW = gx1 - gx0 + 1, gridH = gz1 - gz0 + 1;
                    float[] grid = new float[gridW * gridH];
                    for (int round = 0; round < 3; round++) {
                        long t0 = System.nanoTime();
                        IntStream.range(0, count).parallel().forEach(i -> raws[i] = continents.getValue(tx + (i % w) + offX, tz + (i / w) + offZ));
                        IntStream.range(0, gridW * gridH).parallel().forEach(i -> grid[i] = TerraTerrain.gridContinent(continents, gx0 + (i % gridW), gz0 + (i / gridW)));
                        prepNs = Math.min(prepNs, System.nanoTime() - t0);
                    }
                    float[] none = new float[count], rivers = TerraRivers.columns(n, continents, tx, tz, w, w);
                    int[] g = kernel.heights(tx, tz, w, sea, flats, lows, floods, none, none, temps, rains, raws, rivers, grid, gx0, gz0, gridW, offX, offZ); // warm up
                    long gpuNs = Long.MAX_VALUE;
                    for (int round = 0; round < 5; round++) {
                        long t0 = System.nanoTime();
                        g = kernel.heights(tx, tz, w, sea, flats, lows, floods, none, none, temps, rains, raws, rivers, grid, gx0, gz0, gridW, offX, offZ);
                        gpuNs = Math.min(gpuNs, System.nanoTime() - t0);
                    }
                    int[] cpu = new int[count];
                    long cpuNs = Long.MAX_VALUE;
                    for (int round = 0; round < 3; round++) {
                        long t0 = System.nanoTime();
                        IntStream.range(0, count).parallel().forEach(i -> cpu[i] = TerraTerrain.computeHeight(n, continents, tx + (i % w), tz + (i / w), sea, flats[i], lows[i], floods[i],
                                (double) temps[i], (double) rains[i]));
                        cpuNs = Math.min(cpuNs, System.nanoTime() - t0);
                    }
                    int mismatches = 0;
                    for (int i = 0; i < count; i++) if (cpu[i] != g[i]) mismatches++;
                    System.out.printf("BENCH height %dx%d: GPU %.1f ms, CPU input prep for the GPU path %.1f ms, CPU computeHeight all threads %.1f ms, mismatches %d%n",
                            w, w, gpuNs / 1e6, prepNs / 1e6, cpuNs / 1e6, mismatches);
                    assertEquals(0, mismatches, "heights differ at width " + w);
                }
            }
        }
    }
}
