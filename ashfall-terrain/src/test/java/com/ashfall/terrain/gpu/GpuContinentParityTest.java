package com.ashfall.terrain.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.ContinentalNoise;

/** The GPU's continent value (what the terrain's raw continent input is) must equal {@code ContinentalNoise.getValue} in every bit. Skipped without a GPU. */
class GpuContinentParityTest {

    @Test
    void gpuContinentValueMatchesJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            System.out.println("Continent parity on: " + gpu.name());
            long[] seeds = { 5807981371709050635L, 42L, -7L };
            int total = 0;
            for (long seed : seeds) {
                ContinentalNoise continents = new ContinentalNoise(seed);
                try (GpuContinent kernel = new GpuContinent(gpu, continents)) {
                    Random r = new Random(seed ^ 0xC0FFEEL);
                    // blocks scattered far apart (every coast, gap and island kind turns up) and dense blocks (neighbouring columns)
                    int[][] origins = new int[10][];
                    for (int i = 0; i < origins.length; i++) origins[i] = new int[] { r.nextInt(400_000) - 200_000, r.nextInt(400_000) - 200_000 };
                    origins[0] = new int[] { 0, 0 };
                    // blocks on coasts and between continents, where the separation and the island field matter: found with a coarse CPU scan
                    Random scan = new Random(seed);
                    java.util.List<int[]> coasts = new java.util.ArrayList<>();
                    for (int i = 0; i < 60_000 && coasts.size() < 24; i++) {
                        int sx = scan.nextInt(600_000) - 300_000, sz = scan.nextInt(600_000) - 300_000;
                        float v = continents.getValue(sx, sz);
                        if (Math.abs(v) < 250f) coasts.add(new int[] { sx - 64, sz - 64 });
                    }
                    java.util.List<int[]> blocks = new java.util.ArrayList<>(java.util.Arrays.asList(origins));
                    blocks.addAll(coasts);
                    for (int[] o : blocks) {
                        int w = 128, h = 128;
                        float[] gpuValues = kernel.values(o[0], o[1], w, h);
                        int mismatches = 0;
                        for (int row = 0; row < h; row++) {
                            for (int col = 0; col < w; col++) {
                                float cpu = continents.getValue(o[0] + col, o[1] + row);
                                float g = gpuValues[row * w + col];
                                if (Float.floatToRawIntBits(cpu) != Float.floatToRawIntBits(g)) {
                                    if (mismatches++ < 5) System.out.println("mismatch seed " + seed + " at (" + (o[0] + col) + "," + (o[1] + row) + "): cpu=" + cpu + " gpu=" + g);
                                }
                            }
                        }
                        assertEquals(0, mismatches, mismatches + " of " + w * h + " continent values differ (seed " + seed + ", block " + o[0] + "," + o[1] + ")");
                        total += w * h;
                    }
                }
            }
            System.out.println("Continent parity: " + total + " columns equal");
        }
    }

    @Test
    void gpuContinentGridMatchesJavaBitForBit() throws Exception {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        java.lang.reflect.Method cpuGrid = Class.forName("com.ashfall.terrain.worldgen.TerraTerrain").getDeclaredMethod("gridContinent", ContinentalNoise.class, int.class, int.class);
        cpuGrid.setAccessible(true);
        try (gpu) {
            int total = 0;
            for (long seed : new long[] { 5807981371709050635L, 42L }) {
                ContinentalNoise continents = new ContinentalNoise(seed);
                try (GpuContinent kernel = new GpuContinent(gpu, continents)) {
                    Random r = new Random(seed ^ 0xBEEFL);
                    java.util.List<int[]> blocks = new java.util.ArrayList<>();
                    blocks.add(new int[] { 0, 0 });
                    for (int i = 0; i < 6; i++) blocks.add(new int[] { r.nextInt(40_000) - 20_000, r.nextInt(40_000) - 20_000 });
                    Random scan = new Random(seed);
                    for (int i = 0; i < 60_000 && blocks.size() < 20; i++) {
                        int sx = scan.nextInt(600_000) - 300_000, sz = scan.nextInt(600_000) - 300_000;
                        if (Math.abs(continents.getValue(sx, sz)) < 250f) blocks.add(new int[] { Math.floorDiv(sx, 16) - 20, Math.floorDiv(sz, 16) - 20 });
                    }
                    for (int[] b : blocks) {
                        int gw = 40, gh = 40;
                        float[] g = kernel.grid(b[0], b[1], gw, gh);
                        int mismatches = 0;
                        for (int row = 0; row < gh; row++) {
                            for (int col = 0; col < gw; col++) {
                                float cpu = (Float) cpuGrid.invoke(null, continents, b[0] + col, b[1] + row);
                                if (Float.floatToRawIntBits(cpu) != Float.floatToRawIntBits(g[row * gw + col])) {
                                    if (mismatches++ < 5) System.out.println("grid mismatch seed " + seed + " at " + (b[0] + col) + "," + (b[1] + row) + ": cpu=" + cpu + " gpu=" + g[row * gw + col]);
                                }
                            }
                        }
                        assertEquals(0, mismatches, mismatches + " grid values differ (seed " + seed + ")");
                        total += gw * gh;
                    }
                }
            }
            System.out.println("Continent grid parity: " + total + " grid points equal");
        }
    }

    @Test
    void gpuHypotMatchesJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu; GpuContinent kernel = new GpuContinent(gpu, new ContinentalNoise(1L))) {
            Random r = new Random(77L);
            int n = 1 << 20;
            double[] xs = new double[n], ys = new double[n];
            for (int i = 0; i < n; i++) {
                double scale = Math.pow(10.0, r.nextInt(12) - 4); // 1e-4 .. 1e7: the sizes field differences take
                xs[i] = (r.nextDouble() - 0.5) * scale * (1 + r.nextInt(20));
                ys[i] = (r.nextDouble() - 0.5) * scale * (1 + r.nextInt(20));
                if ((i & 7) == 0) ys[i] = xs[i] * (r.nextBoolean() ? 1.0 : 1.0 + r.nextDouble() * 1e-6); // near-equal operands take the other branch
            }
            double[] gpuOut = kernel.hypot(xs, ys);
            int mismatches = 0, uncovered = 0;
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(gpuOut[i])) {
                    uncovered++;
                    continue;
                }
                if (Double.doubleToRawLongBits(Math.hypot(xs[i], ys[i])) != Double.doubleToRawLongBits(gpuOut[i])) {
                    if (mismatches++ < 5) System.out.println("hypot mismatch (" + xs[i] + "," + ys[i] + "): cpu=" + Math.hypot(xs[i], ys[i]) + " gpu=" + gpuOut[i]);
                }
            }
            System.out.println("Hypot parity: " + (n - uncovered) + " pairs equal, " + uncovered + " outside the port's range");
            assertEquals(0, mismatches, mismatches + " of " + n + " hypot values differ from Math.hypot");
        }
    }

    /** Speed of the continent values: GPU for a 4096 x 4096 block against the CPU on every thread for 1024 x 1024 (scaled). Run with "-Dterra.gpu.bench=true". */
    @Test
    void benchmark() {
        org.junit.jupiter.api.Assumptions.assumeTrue(Boolean.getBoolean("com.ashfall.terrain.gpu.bench"), "set -Dterra.gpu.bench=true to run");
        GpuDevice gpu = GpuDevice.open();
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            ContinentalNoise continents = new ContinentalNoise(5807981371709050635L);
            try (GpuContinent kernel = new GpuContinent(gpu, continents)) {
                kernel.values(0, 0, 256, 256); // warm up: compile, caches
                for (int size : new int[] { 1024, 4096 }) {
                    long t0 = System.nanoTime();
                    float[] g = kernel.values(20_000, -30_000, size, size);
                    long gpuMs = (System.nanoTime() - t0) / 1_000_000L;
                    int cpuSize = 1024;
                    long t1 = System.nanoTime();
                    float[] c = new float[cpuSize * cpuSize];
                    java.util.stream.IntStream.range(0, c.length).parallel().forEach(i -> c[i] = continents.getValue(20_000 + i % cpuSize, -30_000 + i / cpuSize));
                    long cpuMs = (System.nanoTime() - t1) / 1_000_000L;
                    double cpuScaled = cpuMs * ((double) size * size / ((double) cpuSize * cpuSize));
                    System.out.println("Continent bench " + size + "x" + size + ": GPU " + gpuMs + " ms, CPU (all threads, " + cpuSize + "x" + cpuSize + " took " + cpuMs
                            + " ms) " + Math.round(cpuScaled) + " ms scaled, x" + String.format("%.1f", cpuScaled / Math.max(1, gpuMs)));
                }
            }
        }
    }
}
