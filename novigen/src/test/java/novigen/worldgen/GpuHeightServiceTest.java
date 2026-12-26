package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import novigen.config.NovigenConfig;
import novigen.gpu.GpuDevice;

/**
 * End to end: {@code NovigenBiomeSource.heightAt} with the {@code gpuHeight} setting on (tiles from the GPU, the real biome inputs) must give exactly what
 * {@code NovigenTerrain.computeHeight} gives on the CPU for every column asked, and the GPU must really have computed tiles. Skipped without a GPU
 * ({@code -Dnovigen.gpu.required=true} makes that a failure).
 */
class GpuHeightServiceTest {

    private static final int SEA = 63;
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        Registry<net.minecraft.world.level.biome.Biome> registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
    }

    @AfterAll
    static void restore() {
        NovigenConfig.gpuHeight = false;
    }

    @Test
    void heightAtWithGpuEqualsCpu() {
        GpuDevice probe = GpuDevice.open();
        if (Boolean.getBoolean("novigen.gpu.required") && probe == null) throw new AssertionError("novigen.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(probe != null, "no OpenCL GPU on this machine");
        probe.close();
        long mismatches = 0, columns = 0;
        for (long seed : new long[] { 42L, 5807981371709050635L }) {
            source.initForSeed(seed);
            GpuHeightService.clear();
            NovigenConfig.gpuHeight = true;
            int[][] origins = { { 0, 0 }, { 5000, -3000 }, { -12000, 9000 }, { 20000, 20000 } };
            for (int[] o : origins) {
                int x0 = Math.floorDiv(o[0], 256) * 256, z0 = Math.floorDiv(o[1], 256) * 256;
                // a 2x2 block of tiles, asked row by row like a chunk generator walking chunks
                for (int dz = 0; dz < 512; dz++) {
                    for (int dx = 0; dx < 512; dx++) {
                        int wx = x0 + dx, wz = z0 + dz;
                        int got = source.heightAt(wx, wz, SEA);
                        double[] climate = source.climateAt(wx, wz);
                        int want = source.ownLandReaches(wx, wz, 1, 1) ? Math.round(source.heightFAt(wx, wz, SEA)) : NovigenTerrain.computeHeight(source.getTerrainNoise(), source.getContinents(), wx, wz, SEA, source.flatness(wx, wz),
                                source.lowland(wx, wz), source.flooded(wx, wz), source.terraced(wx, wz), source.dunes(wx, wz), climate[0], climate[1]);
                        columns++;
                        if (got != want) {
                            if (mismatches++ < 5) System.out.println("mismatch at (" + wx + "," + wz + "): heightAt=" + got + " computeHeight=" + want);
                        }
                    }
                }
            }
            NovigenConfig.gpuHeight = false;
        }
        System.out.println("SERVICE columns " + columns + ": mismatches " + mismatches + ", GPU tiles computed " + GpuHeightService.tilesComputed());
        assertFalse(GpuHeightService.hasFailed(), "the GPU path gave up during the test");
        assertTrue(GpuHeightService.tilesComputed() >= 8, "the GPU computed too few tiles, the test proves nothing: " + GpuHeightService.tilesComputed());
        assertEquals(0L, mismatches, "heightAt with the GPU differs from computeHeight");
    }
}
