package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.ashfall.terrain.gpu.GpuDevice;

/**
 * A SeedGen worker thread that prefetched a block of biomes on the GPU must read the very biomes the CPU picks, inside the block and outside it, and a thread
 * that did not opt in must not see the block at all. Skipped without a GPU.
 */
class GpuBiomePrefetchTest {

    @Test
    void prefetchedBlockEqualsCpuPick() throws Exception {
        GpuDevice probe = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && probe == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(probe != null, "no OpenCL GPU on this machine");
        probe.close();
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(5807981371709050635L);
        int x0 = 3200, z0 = -4800, w = 160, h = 160;
        AtomicInteger bad = new AtomicInteger();
        AtomicInteger checked = new AtomicInteger();
        // the worker: opts in, prefetches, then reads the block and a ring of columns around it
        Thread worker = new Thread(() -> {
            TerraBiomeSource.useGpuHeightOnThisThread(true);
            source.prefetchGpuBiomes(x0, z0, w, h);
            for (int dz = -8; dz < h + 8; dz++) {
                for (int dx = -8; dx < w + 8; dx++) {
                    Holder<Biome> got = source.getBiomeAtBlock(x0 + dx, z0 + dz);
                    checked.incrementAndGet();
                    if (got != reference(source, x0 + dx, z0 + dz)) bad.incrementAndGet();
                }
            }
            source.forgetGpuBiomes();
        }, "gpu biome worker");
        worker.start();
        worker.join();
        assertFalse(GpuBiomeService.hasFailed(), "the GPU biome switched itself off");
        assertEquals(0, bad.get(), bad + " of " + checked + " columns differ from the CPU pick");
        System.out.println("Biome prefetch: " + checked + " columns read through the GPU block, 0 differ");
    }

    /** the CPU's pick, asked on a thread that never opted in (so it has no block) */
    private static Holder<Biome> reference(TerraBiomeSource source, int x, int z) {
        Holder<Biome>[] out = newArray();
        Thread t = new Thread(() -> out[0] = source.getBiomeAtBlock(x, z));
        t.start();
        try {
            t.join();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        return out[0];
    }

    @SuppressWarnings("unchecked")
    private static Holder<Biome>[] newArray() {
        return (Holder<Biome>[]) new Holder<?>[1];
    }
}
