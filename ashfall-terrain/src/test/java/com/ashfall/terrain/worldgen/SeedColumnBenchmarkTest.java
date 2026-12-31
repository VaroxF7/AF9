package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.gpu.GpuDevice;

/**
 * Headless version of {@code /voxy seedgen bench}: the SeedGen column build (biome + {@code TerraColumns.buildColumn}, the whole column of block states) over a square of
 * 128 block tiles on worker threads, once the way SeedGen's worker threads do it with the GPU (biome and height blocks prefetched per tile) and once on the CPU, with a checksum
 * of every column. Prints the times and whether every column is identical. Only with {@code -Dterra.gpu.bench=true} (a measurement, not a test) and needs a GPU.
 */
class SeedColumnBenchmarkTest {
    private static final int MIN_Y = -96, HEIGHT = 608, SEA = 63;

    @Test
    void gpuVersusCpuColumns() throws Exception {
        assumeTrue(Boolean.getBoolean("com.ashfall.terrain.gpu.bench"), "benchmark only with -Dterra.gpu.bench=true");
        GpuDevice probe = GpuDevice.open();
        assumeTrue(probe != null, "no OpenCL GPU on this machine");
        probe.close();
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(5807981371709050635L);
        int side = Integer.getInteger("terra.bench.side", 6);
        int threads = Integer.getInteger("terra.bench.threads", 4);
        long warmGpu = pass(source, 3200 + 20000, -4800, 2, threads, true, new long[4]);
        long warmCpu = pass(source, 3200 + 40000, -4800, 2, threads, false, new long[4]);
        System.out.printf("SEEDBENCH warm-up: GPU %,d ms for 4 tiles (includes kernel builds), CPU %,d ms for 4 tiles%n", warmGpu, warmCpu);
        TerraBiomeSource.forgetGpuHeights();
        long[] gpuSums = new long[side * side], cpuSums = new long[side * side];
        long gpuMs = pass(source, 3200, -4800, side, threads, true, gpuSums);
        long cpuMs = pass(source, 3200, -4800, side, threads, false, cpuSums);
        long columns = (long) side * side * 128 * 128;
        int different = 0;
        for (int i = 0; i < gpuSums.length; i++) if (gpuSums[i] != cpuSums[i]) different++;
        System.out.printf("SEEDBENCH %,d columns on %d threads: GPU %,d ms (%,d columns/s, %.1f us per column per thread), CPU %,d ms (%,d columns/s, %.1f us per column per thread), x%.2f, %d of %d tile checksums differ, GPU biome failed=%s%n",
                columns, threads, gpuMs, columns * 1000 / Math.max(1, gpuMs), gpuMs * 1000.0 * threads / columns, cpuMs, columns * 1000 / Math.max(1, cpuMs),
                cpuMs * 1000.0 * threads / columns, (double) cpuMs / Math.max(1, gpuMs), different, gpuSums.length, GpuBiomeService.hasFailed());
        assertEquals(0, different, "GPU and CPU columns differ");
    }

    private static long pass(TerraBiomeSource source, int originX, int originZ, int side, int threads, boolean gpu, long[] sums) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        long t0 = System.nanoTime();
        try {
            List<Future<?>> jobs = new ArrayList<>();
            for (int i = 0; i < side * side; i++) {
                final int index = i;
                final int ox = originX + (i % side) * 128, oz = originZ + (i / side) * 128;
                jobs.add(pool.submit(() -> {
                    if (gpu) {
                        TerraBiomeSource.useGpuHeightOnThisThread(true);
                        source.prefetchGpuBiomes(ox - 16, oz - 16, 160, 160);
                        source.prefetchGpuHeights(ox - 1, oz - 1, 130, 130, SEA);
                    }
                    try {
                        BlockState[] states = new BlockState[HEIGHT];
                        int[] slope = new int[1];
                        long sum = 0;
                        for (int dz = 0; dz < 128; dz++) {
                            for (int dx = 0; dx < 128; dx++) {
                                int wx = ox + dx, wz = oz + dz;
                                Holder<Biome> biome = source.getBiomeAtBlock(wx, wz);
                                int surface = TerraColumns.buildColumn(source, biome, wx, wz, MIN_Y, HEIGHT, SEA, states, slope);
                                long h = surface * 31L + slope[0];
                                for (int y = 0; y < HEIGHT; y++) h = h * 1_000_003L + Block.BLOCK_STATE_REGISTRY.getId(states[y]);
                                h = h * 1_000_003L + System.identityHashCode(biome) * 0L + biome.unwrapKey().map(k -> k.location().hashCode()).orElse(0);
                                sum += h * 0x9E3779B97F4A7C15L;
                            }
                        }
                        sums[index] = sum;
                    } finally {
                        if (gpu) {
                            source.forgetGpuBiomes();
                            TerraBiomeSource.useGpuHeightOnThisThread(false);
                        }
                    }
                    return null;
                }));
            }
            for (Future<?> f : jobs) f.get();
        } finally {
            pool.shutdown();
        }
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
