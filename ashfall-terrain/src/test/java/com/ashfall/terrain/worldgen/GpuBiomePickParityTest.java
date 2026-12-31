package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import com.ashfall.terrain.gpu.GpuBiomePick;
import com.ashfall.terrain.gpu.GpuDevice;

/** The GPU's biome pick inputs (cell value, detail noises, flavour, tPick) must equal {@code TerraBiomeSource.pickInputs} in every bit. Skipped without a GPU. */
class GpuBiomePickParityTest {

    private static TerraBiomeSource create(long seed) {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(seed);
        return source;
    }

    @Test
    void gpuPickInputsMatchJavaBitForBit() throws Exception {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            int total = 0;
            for (long seed : new long[] { 5807981371709050635L, 42L, -7L }) {
                TerraBiomeSource source = create(seed);
                try (GpuBiomePick kernel = new GpuBiomePick(gpu, source.gpuClimateNoise(), source.gpuBiomeCell(), TerraBiomeSource.gpuClimateParams(),
                        TerraBiomeSource.gpuCellRing(), source.gpuCellParams())) {
                    Random r = new Random(seed);
                    for (int b = 0; b < 12; b++) {
                        int x0 = r.nextInt(4_000_000) - 2_000_000, z0 = r.nextInt(4_000_000) - 2_000_000;
                        if (b == 0) { x0 = -64; z0 = -64; }
                        int w = 128, h = 128;
                        while (source.ownLandReaches(x0, z0, w, h)) { // the CPU computes these areas
                            x0 = r.nextInt(4_000_000) - 2_000_000;
                            z0 = r.nextInt(4_000_000) - 2_000_000;
                        }
                        double[] g = kernel.inputs(x0, z0, w, h);
                        int mismatches = 0;
                        for (int row = 0; row < h; row++) {
                            for (int col = 0; col < w; col++) {
                                double[] c = source.climateAt(x0 + col, z0 + row);
                                double[] in = source.pickInputsForTest(c[2], c[3]);
                                double[] cpu = { c[0], c[1], c[2], c[3], in[0], in[1], in[2], in[3], in[4] };
                                for (int k = 0; k < GpuBiomePick.STRIDE; k++) {
                                    double gv = g[(row * w + col) * GpuBiomePick.STRIDE + k];
                                    if (Double.doubleToRawLongBits(cpu[k]) != Double.doubleToRawLongBits(gv)) {
                                        if (mismatches++ < 5) System.out.println("pick input mismatch seed " + seed + " at " + (x0 + col) + "," + (z0 + row) + " [" + k + "]: cpu=" + cpu[k] + " gpu=" + gv);
                                    }
                                }
                            }
                        }
                        assertEquals(0, mismatches, mismatches + " pick input values differ (seed " + seed + ")");
                        total += w * h;
                    }
                }
            }
            System.out.println("Biome pick input parity: " + total + " columns equal");
        }
    }
}
