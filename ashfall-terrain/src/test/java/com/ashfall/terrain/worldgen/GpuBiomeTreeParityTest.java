package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuBiomeTree;
import com.ashfall.terrain.gpu.GpuContinent;
import com.ashfall.terrain.gpu.GpuDevice;

/** The GPU's biome pick must equal {@code TerraBiomeSource.getBiomeAtBlock} for every column. Skipped without a GPU. */
class GpuBiomeTreeParityTest {

    private static TerraBiomeSource create(long seed) {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(seed);
        return source;
    }

    @Test
    void gpuBiomePickMatchesJava() throws Exception {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            int total = 0;
            TreeMap<String, Integer> seen = new TreeMap<>();
            for (long seed : new long[] { 5807981371709050635L, 42L, -7L }) {
                TerraBiomeSource source = create(seed);
                TerraBiomeSource.GpuBiomeData data = source.gpuBiomeData();
                int offX = TerraConfig.landmassOffsetX, offZ = TerraConfig.landmassOffsetZ;
                try (GpuContinent continent = new GpuContinent(gpu, source.gpuContinents());
                        GpuBiomeTree tree = new GpuBiomeTree(gpu, TerraGpuConfig.kernelDefines(true), source.gpuTerrainNoise(), source.gpuClimateNoise(), source.gpuBiomeCell(),
                                TerraBiomeSource.gpuClimateParams(), TerraBiomeSource.gpuCellRing(), source.gpuCellParams(), TerraBiomeSource.GPU_SLOT_NAMES, data.tables())) {
                    Random r = new Random(seed);
                    int blocks = Integer.getInteger("terra.test.biomeBlocks", 64);
                    for (int b = 0; b < blocks; b++) {
                        int x0 = r.nextInt(400_000) - 200_000, z0 = r.nextInt(400_000) - 200_000;
                        if (b == 0) { x0 = -64; z0 = -64; }
                        if (b >= blocks - 3) { // small patches the random blocks may all miss
                            do {
                                x0 = r.nextInt(24_000) - 12_000;
                                z0 = r.nextInt(24_000) - 12_000;
                            } while (!TerraHotSprings.is(source.getBiomeAtBlock(x0 + 64, z0 + 64)));
                        }
                        int w = 128, h = 128;
                        while (source.ownLandReaches(x0, z0, w, h)) { // the CPU computes these areas
                            x0 = r.nextInt(400_000) - 200_000;
                            z0 = r.nextInt(400_000) - 200_000;
                        }
                        int gx0 = Math.floorDiv(x0 + offX, 16), gz0 = Math.floorDiv(z0 + offZ, 16);
                        int gridW = (w + 15) / 16 + 3, gridH = (h + 15) / 16 + 3;
                        float[] grid = continent.grid(gx0, gz0, gridW, gridH);
                        int[] g = tree.biomes(x0, z0, w, h, TerraRivers.channels(source.getTerrainNoise(), source.getContinents(), x0, z0, w, h), grid, gx0, gz0, gridW, offX, offZ);
                        int mismatches = 0;
                        for (int row = 0; row < h; row++) {
                            for (int col = 0; col < w; col++) {
                                Holder<Biome> cpu = source.getBiomeAtBlock(x0 + col, z0 + row);
                                int idx = g[row * w + col];
                                Holder<Biome> gpuBiome = idx >= 0 && idx < data.palette().size() ? data.palette().get(idx) : null;
                                String name = cpu.unwrapKey().map(k -> k.location().toString()).orElse("?");
                                seen.merge(name, 1, Integer::sum);
                                if (cpu != gpuBiome) {
                                    if (mismatches++ < 8) {
                                        String gn = gpuBiome == null ? "idx " + idx : gpuBiome.unwrapKey().map(k -> k.location().toString()).orElse("?");
                                        System.out.println("biome mismatch seed " + seed + " at " + (x0 + col) + "," + (z0 + row) + ": cpu=" + name + " gpu=" + gn);
                                    }
                                }
                            }
                        }
                        assertEquals(0, mismatches, mismatches + " biome picks differ (seed " + seed + ", block " + b + ")");
                        total += w * h;
                    }
                }
            }
            assertTrue(seen.getOrDefault(TerraHotSprings.ID, 0) > 0, "no hot springs in the sample");
            System.out.println("Biome tree parity: " + total + " columns equal, " + seen.size() + " distinct biomes: " + seen);
        }
    }
}
