package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuDevice;
import com.ashfall.terrain.gpu.GpuTerrainParts;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Every noise-only building block of {@code TerraTerrain.computeHeight} on the GPU must equal the CPU function in every bit. Skipped without a GPU
 * ({@code -Dterra.gpu.required=true} turns that into a failure). Lives in this package because the CPU functions are package-private.
 */
class GpuTerrainPartsParityTest {

    @Test
    void terrainPartsMatchJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        boolean savedArchipelago = TerraConfig.archipelagoContinents;
        float savedShare = TerraConfig.sparseArchipelagoShare;
        try (gpu) {
            System.out.println("Terrain parts parity on: " + gpu.name());
            int[] mismatches = new int[GpuTerrainParts.PARTS];
            int total = 0;
            // the coast code is chosen by defines: mega archipelagos with mixed, all-Normal and all-Sparse continents, and plain continents
            Object[][] configs = { { true, 0.4f }, { true, 0.0f }, { true, 1.0f }, { false, 0.4f } };
            for (int c = 0; c < configs.length; c++) {
                TerraConfig.archipelagoContinents = (Boolean) configs[c][0];
                TerraConfig.sparseArchipelagoShare = (Float) configs[c][1];
                System.out.println("config archipelagoContinents=" + TerraConfig.archipelagoContinents + " sparseArchipelagoShare=" + TerraConfig.sparseArchipelagoShare);
                for (long seed : new long[] { 42L, 5807981371709050635L ^ 0x9E3779B97F4A7C15L, -1L }) {
                    total += check(gpu, seed, c == 0 ? 1 << 19 : 1 << 17, mismatches);
                }
            }
            int sum = 0;
            for (int p = 0; p < mismatches.length; p++) {
                System.out.println("PARTS " + GpuTerrainParts.NAMES[p] + ": " + mismatches[p] + " mismatches of " + total);
                sum += mismatches[p];
            }
            assertEquals(0, sum, "terrain parts differ from the CPU, see the PARTS lines");
        } finally {
            TerraConfig.archipelagoContinents = savedArchipelago;
            TerraConfig.sparseArchipelagoShare = savedShare;
        }
    }

    /** Compares {@code count} random columns of one seed under the current config; returns {@code count}. */
    private static int check(GpuDevice gpu, long seed, int count, int[] mismatches) {
        final int sea = 63;
        OpenSimplexNoise n = new OpenSimplexNoise(seed);
        try (GpuTerrainParts kernel = new GpuTerrainParts(gpu, n, TerraGpuConfig.kernelDefines())) {
            Random r = new Random(seed ^ 0xC0FFEE);
            int[] wxs = new int[count];
            int[] wzs = new int[count];
            float[] coasts = new float[count];
            float[] lands = new float[count];
            for (int i = 0; i < count; i++) {
                int range = (i & 1) == 0 ? 40_000 : 30_000_000; // half near the origin where rivers, islands and coasts are dense, half far out
                wxs[i] = r.nextInt(2 * range) - range;
                wzs[i] = r.nextInt(2 * range) - range;
                // mostly about -580..620, so the island branches (coast < -24) are exercised; every third column -2600..2600, so the archipelago's
                // far-sea exit (below -1000) and the deep inland are too
                coasts[i] = i % 3 == 2 ? (r.nextFloat() - 0.5f) * 5200f : (r.nextFloat() - 0.4f) * 1200f - 100f;
                lands[i] = 40f + r.nextFloat() * 260f;
            }
            float[] rivers = new float[4 * count];
            for (int i = 0; i < count; i++) {
                rivers[4 * i] = r.nextFloat() * 120f - 15f; // a third of them in or right beside the channel
                if (i % 3 == 0) rivers[4 * i] = r.nextFloat() * 20f - 15f;
                rivers[4 * i + 1] = 1f + r.nextFloat() * 24f;
                rivers[4 * i + 2] = r.nextFloat() * 2f - 1f;
                rivers[4 * i + 3] = r.nextFloat();
            }
            float[] g = kernel.parts(wxs, wzs, coasts, lands, rivers, sea);
            for (int i = 0; i < count; i++) {
                int wx = wxs[i], wz = wzs[i];
                float land = lands[i];
                TerraRivers.Sample river = new TerraRivers.Sample(rivers[4 * i], rivers[4 * i + 1], rivers[4 * i + 2], rivers[4 * i + 3]);
                float maxDepth = TerraTerrain.riverMaxDepth(n, wx, wz);
                float[] cpu = new float[GpuTerrainParts.PARTS];
                cpu[0] = TerraHighlands.height(n, wx, wz, land / 260.0f, Math.abs(coasts[i]), 6.0f * Math.abs(river.bank()), null);
                cpu[1] = TerraTerrain.closedGround(river.bank(), river.tunnel(), land, 0.5f, sea);
                cpu[2] = TerraTerrain.carveMouth(land - 110f, river, maxDepth, -Math.abs(coasts[i] * 0.25f), sea);
                cpu[3] = maxDepth;
                cpu[4] = TerraTerrain.coastRagged(n, wx, wz);
                cpu[5] = TerraTerrain.coastNotch(n, wx, wz);
                cpu[6] = TerraTerrain.effectiveCoast(n, coasts[i], wx, wz);
                cpu[7] = TerraTerrain.beachWidth(n, wx, wz);
                cpu[8] = TerraTerrain.stonyShore(n, wx, wz) ? 1.0f : 0.0f;
                cpu[9] = TerraTerrain.carveValley(n, wx, wz, land, river.bank(), river.half(), sea);
                cpu[10] = TerraTerrain.carveChannel(land, maxDepth, river.bank(), river.half(), river.bend(), sea);
                cpu[11] = TerraTerrain.bedDepth(maxDepth, river.bank(), river.half(), river.bend());
                cpu[12] = TerraTerrain.riverPool(n, wx, wz);
                cpu[13] = TerraTerrain.smin(land, coasts[i], 8.0f);
                cpu[14] = Math.round(land);
                cpu[15] = TerraTerrain.warpX(n, wx, wz, 0.0022f, 160.0f);
                cpu[16] = TerraTerrain.rockyRidgeStrength(n, wx, wz, (land - 170.0f) / 130.0f);
                cpu[17] = TerraTerrain.rockyRidgeWidth(n, wx, wz);
                cpu[18] = TerraTerrain.rockyRidgeRelief(n, wx, wz);
                cpu[19] = TerraTerrain.rockyShore(n, wx, wz, coasts[i] * 0.25f, sea);
                float shoreD = Math.abs(coasts[i] * 0.25f);
                cpu[20] = TerraTerrain.cliffLand(n, wx, wz, shoreD, land, sea, TerraTerrain.cliffStrength(n, wx, wz))
                        + TerraTerrain.cliffStack(n, wx, wz, shoreD, 1.0f) + TerraTerrain.beachProfile(n, wx, wz, shoreD);
                for (int p = 0; p < GpuTerrainParts.PARTS; p++) {
                    float gv = g[i * GpuTerrainParts.PARTS + p];
                    if (Float.floatToRawIntBits(cpu[p]) != Float.floatToRawIntBits(gv)) {
                        if (mismatches[p]++ < 3) System.out.println("mismatch " + GpuTerrainParts.NAMES[p] + " at (" + wx + "," + wz + "): cpu=" + cpu[p] + " gpu=" + gv);
                    }
                }
            }
        }
        return count;
    }
}
