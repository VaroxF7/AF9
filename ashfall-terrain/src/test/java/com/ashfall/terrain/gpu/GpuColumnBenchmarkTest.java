package com.ashfall.terrain.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Go/no-go for the GPU height port: 60 simplex samples per column (about what computeHeight takes) on the GPU against the same work on all CPU threads.
 * It also checks that every column sum is bit-identical. Runs only with {@code -Dterra.gpu.bench=true} (it is a measurement, not a test) and needs a GPU.
 */
class GpuColumnBenchmarkTest {

    @Test
    void sixtySamplesPerColumn() {
        assumeTrue(Boolean.getBoolean("com.ashfall.terrain.gpu.bench"), "benchmark only with -Dterra.gpu.bench=true");
        GpuDevice gpu = GpuDevice.open();
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            OpenSimplexNoise noise = new OpenSimplexNoise(42L ^ 0x9E3779B97F4A7C15L);
            int samples = 60;
            Random r = new Random(7);
            float[] scales = new float[samples];
            float[] offX = new float[samples];
            float[] offZ = new float[samples];
            float[] pool = { 3.1f, 4.5f, 7f, 9f, 11f, 12f, 16f, 19f, 28f, 30f, 37f, 52f, 55f, 75f, 88f, 120f, 150f, 170f, 250f, 400f, 900f, 1500f };
            for (int k = 0; k < samples; k++) {
                scales[k] = pool[r.nextInt(pool.length)];
                offX[k] = r.nextInt(600) - 300;
                offZ[k] = r.nextInt(600) - 300;
            }
            try (GpuSimplex2 kernel = new GpuSimplex2(gpu, noise)) {
                for (int width : new int[] { 64, 256, 1024, 2048 }) {
                    int count = width * width;
                    int wx0 = 100_000, wz0 = -250_000;
                    kernel.columnSums(scales, offX, offZ, wx0, wz0, width); // warm up
                    long gpuNs = Long.MAX_VALUE;
                    float[] gpuOut = null;
                    for (int round = 0; round < 7; round++) {
                        long t0 = System.nanoTime();
                        gpuOut = kernel.columnSums(scales, offX, offZ, wx0, wz0, width);
                        gpuNs = Math.min(gpuNs, System.nanoTime() - t0);
                    }
                    float[] cpuOut = new float[count];
                    final int w = width, fx = wx0, fz = wz0;
                    IntStream.range(0, count).parallel().forEach(i -> cpuOut[i] = GpuSimplex2.cpuColumnSum(noise, scales, offX, offZ, fx + (i % w), fz + (i / w)));
                    long cpuNs = Long.MAX_VALUE;
                    for (int round = 0; round < 5; round++) {
                        long t0 = System.nanoTime();
                        IntStream.range(0, count).parallel().forEach(i -> cpuOut[i] = GpuSimplex2.cpuColumnSum(noise, scales, offX, offZ, fx + (i % w), fz + (i / w)));
                        cpuNs = Math.min(cpuNs, System.nanoTime() - t0);
                    }
                    long cpu1 = 0;
                    int sample = Math.min(count, 16384);
                    long t0 = System.nanoTime();
                    for (int i = 0; i < sample; i++) GpuSimplex2.cpuColumnSum(noise, scales, offX, offZ, wx0 + (i % w), wz0 + (i / w));
                    cpu1 = (System.nanoTime() - t0) * count / sample;
                    int mismatches = 0;
                    for (int i = 0; i < count; i++) if (Float.floatToRawIntBits(cpuOut[i]) != Float.floatToRawIntBits(gpuOut[i])) mismatches++;
                    System.out.printf("BENCH %dx%d columns (%d samples each): GPU %.2f ms, CPU all threads %.2f ms, CPU one thread %.2f ms (est.), mismatches %d%n",
                            width, width, samples, gpuNs / 1e6, cpuNs / 1e6, cpu1 / 1e6, mismatches);
                    assertEquals(0, mismatches, "column sums differ from the CPU at width " + width);
                }
            }
        }
    }
}
