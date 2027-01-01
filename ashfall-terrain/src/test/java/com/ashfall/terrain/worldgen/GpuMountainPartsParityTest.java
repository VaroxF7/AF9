package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.gpu.GpuDevice;
import com.ashfall.terrain.gpu.GpuMountainParts;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Mountains, hill relief, Highland Savanna mask, emerald weight and the slope limiter on the GPU must equal the CPU in every bit, over whole 256x256 tiles chosen
 * where mountains really stand (and two plain tiles). Skipped without a GPU ({@code -Dterra.gpu.required=true} makes that a failure).
 */
class GpuMountainPartsParityTest {

    private static final int TILE = 256;
    private static final int MARGIN = 64; // the limiter looks at most 40 blocks out, the grid needs one more cell each side

    @Test
    void mountainPartsMatchJavaBitForBit() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("com.ashfall.terrain.gpu.required") && gpu == null) throw new AssertionError("com.ashfall.terrain.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            System.out.println("Mountain parts parity on: " + gpu.name());
            final int sea = 63;
            int[] mismatches = new int[GpuMountainParts.PARTS];
            long total = 0;
            long mountainColumns = 0;
            for (long seed : new long[] { 42L, 5807981371709050635L }) {
                OpenSimplexNoise n = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
                ContinentalNoise continents = new ContinentalNoise(seed);
                int offX = TerraConfig.landmassOffsetX, offZ = TerraConfig.landmassOffsetZ;
                // tiles where mountains stand: scan the map at a coarse stride
                List<int[]> tiles = new ArrayList<>();
                for (int x = -24000; x <= 24000 && tiles.size() < 5; x += 512) {
                    for (int z = -24000; z <= 24000 && tiles.size() < 5; z += 512) {
                        float mask = TerraMountains.mountainMask(n, x, z);
                        float fade = TerraTerrain.coastFade(n, x, z, TerraTerrain.effectiveCoast(n, TerraTerrain.continentValue(continents, x + offX, z + offZ), x, z));
                        if (mask * fade > 0.5f) tiles.add(new int[] { x - TILE / 2, z - TILE / 2 });
                    }
                }
                tiles.add(new int[] { 1000, 1000 });
                tiles.add(new int[] { -9000, 7000 });
                System.out.println("seed " + seed + ": " + (tiles.size() - 2) + " mountain tiles found");
                try (GpuMountainParts kernel = new GpuMountainParts(gpu, n, TerraGpuConfig.kernelDefines())) {
                    for (int[] tile : tiles) {
                        int count = TILE * TILE;
                        int[] wxs = new int[count], wzs = new int[count];
                        float[] flats = new float[count], temps = new float[count], rains = new float[count];
                        Random r = new Random(seed ^ tile[0] * 31L ^ tile[1]);
                        for (int i = 0; i < count; i++) {
                            wxs[i] = tile[0] + (i % TILE);
                            wzs[i] = tile[1] + (i / TILE);
                            flats[i] = r.nextFloat() < 0.3f ? 0.0f : r.nextFloat();
                            temps[i] = (float) (r.nextDouble() * 1.6 - 0.7);
                            rains[i] = (float) (r.nextDouble() * 1.6 - 0.8);
                        }
                        // the continent grid on the 16-block grid over the tile plus margin, in the landmass-offset space
                        int gx0 = Math.floorDiv(tile[0] + offX - MARGIN, 16), gz0 = Math.floorDiv(tile[1] + offZ - MARGIN, 16);
                        int gx1 = Math.floorDiv(tile[0] + TILE + offX + MARGIN, 16) + 1, gz1 = Math.floorDiv(tile[1] + TILE + offZ + MARGIN, 16) + 1;
                        int gridW = gx1 - gx0 + 1, gridH = gz1 - gz0 + 1;
                        float[] grid = new float[gridW * gridH];
                        for (int gz = 0; gz < gridH; gz++) for (int gx = 0; gx < gridW; gx++) grid[gz * gridW + gx] = TerraTerrain.gridContinent(continents, gx0 + gx, gz0 + gz);
                        float[] g = kernel.parts(wxs, wzs, flats, temps, rains, grid, gx0, gz0, gridW, offX, offZ);
                        for (int i = 0; i < count; i++) {
                            int wx = wxs[i], wz = wzs[i];
                            float flat = flats[i];
                            double temp = temps[i], rain = rains[i];
                            float[] cpu = new float[GpuMountainParts.PARTS];
                            cpu[0] = TerraMountains.mountainMask(n, wx, wz);
                            cpu[1] = TerraTectonics.hillRelief(n, wx, wz);
                            cpu[2] = TerraTerrain.highlandMask(n, wx, wz, temp);
                            cpu[3] = TerraTerrain.effectiveCoast(n, TerraTerrain.continentValue(continents, wx + offX, wz + offZ), wx, wz);
                            cpu[4] = cpu[0] * TerraTerrain.coastFade(n, wx, wz, cpu[3]);
                            cpu[5] = TerraMountains.mountainElevation(n, wx, wz, cpu[4], flat, temp, rain);
                            cpu[6] = cpu[4] > 0.0f ? TerraTerrain.limitedMountainElevation(n, continents, wx, wz, cpu[4], flat, temp, rain) : 0.0f;
                            cpu[7] = TerraMountains.emeraldWeight(n, wx, wz, temp);
                            cpu[8] = TerraMountains.rubyWeight(n, wx, wz, temp);
                            if (cpu[4] > 0.0f) mountainColumns++;
                            for (int p = 0; p < GpuMountainParts.PARTS; p++) {
                                float gv = g[i * GpuMountainParts.PARTS + p];
                                if (Float.floatToRawIntBits(cpu[p]) != Float.floatToRawIntBits(gv)) {
                                    if (mismatches[p]++ < 3) System.out.println("mismatch " + GpuMountainParts.NAMES[p] + " at (" + wx + "," + wz + "): cpu=" + cpu[p] + " gpu=" + gv);
                                }
                            }
                        }
                        total += count;
                    }
                }
            }
            int sum = 0;
            for (int p = 0; p < mismatches.length; p++) {
                System.out.println("MPARTS " + GpuMountainParts.NAMES[p] + ": " + mismatches[p] + " mismatches of " + total);
                sum += mismatches[p];
            }
            System.out.println("MPARTS columns with mountains > 0: " + mountainColumns + " of " + total);
            assertTrue(mountainColumns > 10_000, "the tiles hold too few mountain columns to prove anything: " + mountainColumns);
            assertEquals(0, sum, "mountain parts differ from the CPU, see the MPARTS lines");
        }
    }
}
