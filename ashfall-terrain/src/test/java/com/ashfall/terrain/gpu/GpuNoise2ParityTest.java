package com.ashfall.terrain.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.PerlinNoise;

/**
 * The GPU's {@code noise2} must equal {@link PerlinNoise#noise2} in every bit, or the terrain would change. Skipped (not failed) when the machine has no
 * OpenCL GPU, so it passes on CI-less cloud sessions; run it on a PC with a GPU to prove parity ({@code -Dterra.gpu.required=true} turns a missing
 * GPU into a failure).
 */
class GpuNoise2ParityTest {

    @Test
    void gpuNoise2MatchesJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required")) assumeTrueOrFail(gpu != null);
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            System.out.println("GPU parity on: " + gpu.name());
            for (long seed : new long[] { 42L, 5807981371709050635L, -1L }) {
                PerlinNoise noise = new PerlinNoise(seed);
                try (GpuNoise2 kernel = new GpuNoise2(gpu, noise)) {
                    Random r = new Random(seed ^ 0x5DEECE66DL);
                    int n = 1 << 20;
                    float[] xs = new float[n];
                    float[] ys = new float[n];
                    for (int i = 0; i < n; i++) {
                        // the shapes Terra really samples: world coordinate / scale (+ offset), from the origin out to far over the 30M border
                        int wx = r.nextInt(60_000_000) - 30_000_000;
                        int wz = r.nextInt(60_000_000) - 30_000_000;
                        float scale = new float[] { 3.1f, 4.5f, 7f, 9f, 16f, 30f, 88f, 250f, 900f, 1500f }[r.nextInt(10)];
                        xs[i] = (i & 3) == 0 ? (r.nextFloat() - 0.5f) * 4000f : wx / scale + 17.0f;
                        ys[i] = (i & 3) == 0 ? (r.nextFloat() - 0.5f) * 4000f : wz / scale - 91.0f;
                    }
                    float[] gpuOut = kernel.noise2(xs, ys);
                    int mismatches = 0;
                    for (int i = 0; i < n; i++) {
                        float cpu = noise.noise2(xs[i], ys[i]);
                        if (Float.floatToRawIntBits(cpu) != Float.floatToRawIntBits(gpuOut[i])) {
                            if (mismatches++ < 5) System.out.println("mismatch " + i + " at (" + xs[i] + "," + ys[i] + "): cpu=" + cpu + " gpu=" + gpuOut[i]);
                        }
                    }
                    assertEquals(0, mismatches, mismatches + " of " + n + " noise2 values differ from the CPU (seed " + seed + ")");
                }
            }
        }
    }

    private static void assumeTrueOrFail(boolean ok) {
        if (!ok) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
    }
}
