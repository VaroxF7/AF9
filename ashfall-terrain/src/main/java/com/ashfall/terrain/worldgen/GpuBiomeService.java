package com.ashfall.terrain.worldgen;

import java.util.Arrays;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * The biome of a block of columns from the GPU, for the worker threads of a SeedGen fill (see {@link TerraBiomeSource#prefetchGpuBiomes}). The kernel is
 * {@code TerraBiomeSource.computeBiome} ported line for line and checked against it on 3 million columns ({@code GpuBiomeTreeParityTest}); on top of that a
 * canary block is compared with the CPU the first time a kernel is built, and any difference or failure switches the GPU biome off for the session (the CPU
 * then answers, nothing else changes).
 */
final class GpuBiomeService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CANARY = 96;

    private GpuBiomeService() {}

    private static volatile boolean failed;
    private static volatile boolean announced;
    /** Several terrains can ask at once (each SeedGen worker may own its own biome source), so the kernels of the last few are kept instead of rebuilding and closing one per request. */
    private static final int MAX_BACKENDS = 6;
    private static final java.util.LinkedHashMap<Object, Backend> BACKENDS = new java.util.LinkedHashMap<>(16, 0.75f, true);

    static boolean hasFailed() {
        return failed;
    }

    /** Biomes of the {@code w x h} columns whose first one (row-major) is (x0, z0); null when the CPU must answer. Never throws. */
    @SuppressWarnings("unchecked")
    static Holder<Biome>[] compute(TerraBiomeSource source, int x0, int z0, int w, int h) {
        if (failed) return null;
        try {
            NoiseGenerator noise = source.getTerrainNoise();
            if (!(noise instanceof OpenSimplexNoise)) return null;
            if (source.ownLandReaches(x0, z0, w, h)) return null; // the kernel knows neither the Arctic nor the Acidic Plain
            ContinentalNoise continents = source.getContinents();
            TerraBiomeSource.GpuBiomeData data = source.gpuBiomeData();
            int offX = TerraConfig.landmassOffsetX, offZ = TerraConfig.landmassOffsetZ;
            Backend b;
            synchronized (GpuBiomeService.class) {
                String defines = TerraGpuConfig.kernelDefines(continents != null);
                Object key = java.util.List.of(System.identityHashCode(source), System.identityHashCode(noise), System.identityHashCode(continents), defines,
                        Arrays.toString(TerraBiomeSource.gpuClimateParams()), Arrays.toString(source.gpuCellParams()), Arrays.hashCode(data.tables().slots()),
                        Arrays.hashCode(data.tables().poolStart()), Arrays.hashCode(data.tables().entIdx()), Arrays.hashCode(data.tables().entFlags()),
                        Arrays.hashCode(data.tables().rareOk()), offX, offZ);
                b = BACKENDS.get(key);
                if (b == null) {
                    Backend fresh = new Backend(source, (OpenSimplexNoise) noise, continents, defines, data);
                    // the canary: a block of columns near the first request must come out equal to the CPU's pick, or the GPU biome stays off
                    int cx = x0, cz = z0;
                    int[] got = fresh.pick(cx, cz, CANARY, CANARY, offX, offZ);
                    for (int i = 0; i < got.length; i++) {
                        Holder<Biome> cpu = source.getBiomeAtBlock(cx + (i % CANARY), cz + (i / CANARY));
                        if (got[i] < 0 || got[i] >= data.palette().size() || data.palette().get(got[i]) != cpu) {
                            fresh.close();
                            failed = true;
                            LOGGER.warn("Terra GPU biome is off for this session: the canary block differs from the CPU at {},{}", cx + (i % CANARY), cz + (i / CANARY));
                            return null;
                        }
                    }
                    BACKENDS.put(key, fresh);
                    b = fresh;
                    var it = BACKENDS.entrySet().iterator();
                    while (BACKENDS.size() > MAX_BACKENDS && it.hasNext()) {
                        Backend eldest = it.next().getValue();
                        if (eldest == b) continue;
                        it.remove();
                        eldest.close(); // waits for a pick that is still running on it; a later pick on it answers "closed" and that block comes from the CPU
                    }
                }
            }
            long t0 = System.nanoTime();
            int[] idx;
            try {
                idx = b.pick(x0, z0, w, h, offX, offZ);
            } catch (IllegalStateException notExact) {
                // one block where the GPU could not answer exactly (a continent value): the CPU picks this block, the GPU stays on
                return null;
            }
            java.util.List<Holder<Biome>> palette = data.palette();
            Holder<Biome>[] out = (Holder<Biome>[]) new Holder<?>[idx.length];
            for (int i = 0; i < idx.length; i++) {
                if (idx[i] < 0 || idx[i] >= palette.size()) return null;
                out[i] = palette.get(idx[i]);
            }
            if (!announced) {
                announced = true;
                LOGGER.info("Terra GPU biome is on: first {}x{} block in {} ms on {}", w, h, (System.nanoTime() - t0) / 1_000_000L, b.deviceName());
            }
            return out;
        } catch (Throwable t) {
            failed = true;
            LOGGER.warn("Terra GPU biome is switched off for this session, the CPU picks the biomes: {}", t.toString());
            return null;
        }
    }

    /** The only class here that touches the OpenCL binding, so a missing binding fails inside it (caught above). */
    private static final class Backend {
        private final com.ashfall.terrain.gpu.GpuDevice device;
        private final com.ashfall.terrain.gpu.GpuBiomeTree tree;
        private final com.ashfall.terrain.gpu.GpuContinent continentKernel;
        private final ContinentalNoise continents;
        private final OpenSimplexNoise noise;

        Backend(TerraBiomeSource source, OpenSimplexNoise noise, ContinentalNoise continents, String defines, TerraBiomeSource.GpuBiomeData data) {
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                this.device = com.ashfall.terrain.gpu.GpuDevice.shared();
                if (this.device == null) throw new IllegalStateException("no usable OpenCL GPU");
                this.continents = continents;
                this.noise = noise;
                this.tree = new com.ashfall.terrain.gpu.GpuBiomeTree(this.device, defines, noise, source.gpuClimateNoise(), source.gpuBiomeCell(), TerraBiomeSource.gpuClimateParams(),
                        TerraBiomeSource.gpuCellRing(), source.gpuCellParams(), TerraBiomeSource.GPU_SLOT_NAMES, data.tables());
                this.continentKernel = continents != null ? new com.ashfall.terrain.gpu.GpuContinent(this.device, continents) : null;
            }
        }

        private boolean closed;

        synchronized int[] pick(int x0, int z0, int w, int h, int offX, int offZ) {
            if (this.closed) throw new IllegalStateException("GPU biome kernels were closed");
            float[] rivers = TerraRivers.channels(this.noise, this.continents, x0, z0, w, h); // before the lock: work of the processor
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                return pickLocked(x0, z0, w, h, rivers, offX, offZ);
            }
        }

        private int[] pickLocked(int x0, int z0, int w, int h, float[] rivers, int offX, int offZ) {
            int gx0 = Math.floorDiv(x0 + offX, 16), gz0 = Math.floorDiv(z0 + offZ, 16);
            int gx1 = Math.floorDiv(x0 + w - 1 + offX, 16), gz1 = Math.floorDiv(z0 + h - 1 + offZ, 16);
            int gridW = gx1 - gx0 + 2, gridH = gz1 - gz0 + 2;
            float[] grid;
            if (this.continentKernel != null) {
                grid = this.continentKernel.grid(gx0, gz0, gridW, gridH); // throws when a value is not exact on the GPU: the caller falls back to the CPU
            } else {
                grid = new float[1];
            }
            return this.tree.biomes(x0, z0, w, h, rivers, grid, gx0, gz0, gridW, offX, offZ);
        }

        String deviceName() {
            return this.device.name();
        }

        synchronized void close() {
            if (this.closed) return;
            this.closed = true;
            synchronized (com.ashfall.terrain.gpu.GpuDevice.GPU_LOCK) {
                try {
                    if (this.continentKernel != null) this.continentKernel.close();
                    this.tree.close();
                    this.device.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
