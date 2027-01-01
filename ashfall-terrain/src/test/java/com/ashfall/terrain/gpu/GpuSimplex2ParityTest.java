package com.ashfall.terrain.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.OpenSimplexNoise;

/** The GPU's OpenSimplex {@code noise2} (what the terrain height samples) must equal Java's in every bit. Skipped without a GPU. */
class GpuSimplex2ParityTest {

    @Test
    void gpuSimplexNoise2MatchesJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            System.out.println("Simplex parity on: " + gpu.name());
            for (long seed : new long[] { 42L, 5807981371709050635L ^ 0x9E3779B97F4A7C15L, -1L }) {
                OpenSimplexNoise noise = new OpenSimplexNoise(seed);
                try (GpuSimplex2 kernel = new GpuSimplex2(gpu, noise)) {
                    Random r = new Random(seed ^ 0x5DEECE66DL);
                    int n = 1 << 20;
                    float[] xs = new float[n];
                    float[] ys = new float[n];
                    float[] scales = { 3.1f, 4.5f, 7f, 9f, 11f, 12f, 16f, 19f, 28f, 30f, 37f, 52f, 55f, 75f, 88f, 120f, 150f, 170f, 250f, 400f, 900f, 1500f };
                    for (int i = 0; i < n; i++) {
                        int wx = r.nextInt(60_000_000) - 30_000_000;
                        int wz = r.nextInt(60_000_000) - 30_000_000;
                        float scale = scales[r.nextInt(scales.length)];
                        if ((i & 3) == 0) {
                            xs[i] = (r.nextFloat() - 0.5f) * 4000f;
                            ys[i] = (r.nextFloat() - 0.5f) * 4000f;
                        } else {
                            xs[i] = wx / scale + 17.0f;
                            ys[i] = wz / scale - 91.0f;
                        }
                    }
                    float[] gpuOut = kernel.noise2(xs, ys);
                    int mismatches = 0;
                    for (int i = 0; i < n; i++) {
                        float cpu = noise.noise2(xs[i], ys[i]);
                        if (Float.floatToRawIntBits(cpu) != Float.floatToRawIntBits(gpuOut[i])) {
                            if (mismatches++ < 5) System.out.println("mismatch " + i + " at (" + xs[i] + "," + ys[i] + "): cpu=" + cpu + " gpu=" + gpuOut[i]);
                        }
                    }
                    assertEquals(0, mismatches, mismatches + " of " + n + " simplex noise2 values differ from the CPU (seed " + seed + ")");
                }
            }
        }
    }
}
