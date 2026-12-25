package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import novigen.gpu.GpuClimate;
import novigen.gpu.GpuDevice;

/** The GPU's climate (temperature, rain, warped position) must equal {@code NovigenBiomeSource.climateAt} in every bit. Skipped without a GPU. */
class GpuClimateParityTest {

    private static NovigenBiomeSource create(long seed) {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenBiomeSource source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(seed);
        return source;
    }

    @Test
    void gpuClimateMatchesJavaBitForBit() throws Exception {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("novigen.gpu.required") && gpu == null) throw new AssertionError("novigen.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            int total = 0;
            for (long seed : new long[] { 5807981371709050635L, 42L, -7L }) {
                NovigenBiomeSource source = create(seed);
                try (GpuClimate kernel = new GpuClimate(gpu, source.gpuClimateNoise(), NovigenBiomeSource.gpuClimateParams())) {
                    Random r = new Random(seed);
                    for (int b = 0; b < 12; b++) {
                        int x0 = r.nextInt(2_000_000) - 1_000_000, z0 = r.nextInt(2_000_000) - 1_000_000;
                        if (b == 0) { x0 = 0; z0 = 0; }
                        int w = 128, h = 128;
                        while (source.ownLandReaches(x0, z0, w, h)) { // the Arctic chills the CPU climate, the kernel does not know it (the GPU services skip these areas)
                            x0 = r.nextInt(2_000_000) - 1_000_000;
                            z0 = r.nextInt(2_000_000) - 1_000_000;
                        }
                        double[] g = kernel.climate(x0, z0, w, h);
                        int mismatches = 0;
                        for (int row = 0; row < h; row++) {
                            for (int col = 0; col < w; col++) {
                                double[] cpu = source.climateAt(x0 + col, z0 + row);
                                for (int k = 0; k < 4; k++) {
                                    if (Double.doubleToRawLongBits(cpu[k]) != Double.doubleToRawLongBits(g[(row * w + col) * 4 + k])) {
                                        if (mismatches++ < 5) System.out.println("climate mismatch seed " + seed + " at " + (x0 + col) + "," + (z0 + row) + " [" + k + "]: cpu=" + cpu[k] + " gpu=" + g[(row * w + col) * 4 + k]);
                                    }
                                }
                            }
                        }
                        assertEquals(0, mismatches, mismatches + " climate values differ (seed " + seed + ")");
                        total += w * h;
                    }
                }
            }
            System.out.println("Climate parity: " + total + " columns equal");
        }
    }
}
