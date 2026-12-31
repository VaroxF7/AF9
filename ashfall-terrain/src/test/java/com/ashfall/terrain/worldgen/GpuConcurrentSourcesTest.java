package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuDevice;

/**
 * SeedGen workers can each own a terrain, so several biome sources use the GPU services at the same moment. The kernels of one source must not be closed
 * while another worker is still running on them (that corrupted the native heap in a real fill: exit code 0xc0000374 two seconds after the fill started).
 * Skipped without a GPU.
 */
class GpuConcurrentSourcesTest {

    @Test
    void severalSourcesAtOnceStayExactAndAlive() throws Exception {
        GpuDevice probe = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && probe == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(probe != null, "no OpenCL GPU on this machine");
        probe.close();
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        TerraConfig.gpuHeight = true;
        // more sources than the services keep kernels for, all with the same seed so the answers can be compared
        int sources = 9, threads = 4, rounds = 12;
        List<TerraBiomeSource> list = new ArrayList<>();
        for (int i = 0; i < sources; i++) {
            TerraBiomeSource s = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
            s.initForSeed(5807981371709050635L);
            list.add(s);
        }
        AtomicInteger bad = new AtomicInteger(), checked = new AtomicInteger();
        List<Throwable> errors = new ArrayList<>();
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int id = t;
            Thread w = new Thread(() -> {
                try {
                    TerraBiomeSource.useGpuHeightOnThisThread(true);
                    for (int r = 0; r < rounds; r++) {
                        TerraBiomeSource s = list.get((id * 3 + r) % sources);
                        int x0 = 3200 + (id * 7 + r) * 160, z0 = -4800 + r * 96;
                        s.prefetchGpuBiomes(x0 - 16, z0 - 16, 96 + 32, 96 + 32);
                        s.prefetchGpuHeights(x0 - 1, z0 - 1, 96 + 2, 96 + 2, 63);
                        for (int dz = 0; dz < 96; dz += 5) {
                            for (int dx = 0; dx < 96; dx += 5) {
                                Holder<Biome> b = s.getBiomeAtBlock(x0 + dx, z0 + dz);
                                int h = s.heightAt(x0 + dx, z0 + dz, 63);
                                checked.incrementAndGet();
                                if (b == null || h == Integer.MIN_VALUE) bad.incrementAndGet();
                            }
                        }
                        s.forgetGpuBiomes();
                    }
                } catch (Throwable e) {
                    synchronized (errors) {
                        errors.add(e);
                    }
                }
            }, "gpu worker " + t);
            workers.add(w);
            w.start();
        }
        for (Thread w : workers) w.join();
        assertEquals(0, errors.size(), errors.toString());
        assertFalse(GpuBiomeService.hasFailed(), "the GPU biome switched itself off");
        assertFalse(GpuHeightService.hasFailed(), "the GPU height switched itself off");
        assertEquals(0, bad.get());
        System.out.println("Concurrent sources: " + checked + " columns read from " + sources + " sources on " + threads + " threads, GPU still on");
    }
}
