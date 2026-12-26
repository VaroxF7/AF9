package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import novigen.config.NovigenConfig;
import novigen.gpu.GpuDevice;
import novigen.gpu.GpuHeightTile;
import novigen.util.ContinentalNoise;
import novigen.util.OpenSimplexNoise;

/**
 * The GPU height of whole 256x256 tiles must equal {@code NovigenTerrain.computeHeight} for every column: tiles of mountains, of coast, of open sea with
 * islands, and plain land, with the biome layer's inputs (flat, lowland, flooded, temp, rain) varied per column. Skipped without a GPU
 * ({@code -Dnovigen.gpu.required=true} makes that a failure).
 */
class GpuHeightTileParityTest {

    private static final int TILE = 256;
    private static final int MARGIN = 64;

    @Test
    void gpuHeightEqualsComputeHeight() {
        GpuDevice gpu = GpuDevice.open();
        if (Boolean.getBoolean("novigen.gpu.required") && gpu == null) throw new AssertionError("novigen.gpu.required is set but no OpenCL GPU was found");
        assumeTrue(gpu != null, "no OpenCL GPU on this machine");
        try (gpu) {
            System.out.println("Height tile parity on: " + gpu.name());
            final int sea = 63;
            long total = 0, mismatches = 0;
            long mountainCols = 0, oceanCols = 0, islandCols = 0, coastCols = 0, rampCols = 0, rockyCols = 0, highlandCols = 0;
            int worst = 0;
            for (long seed : new long[] { 42L, 5807981371709050635L }) {
                OpenSimplexNoise n = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
                ContinentalNoise continents = new ContinentalNoise(seed);
                int offX = NovigenConfig.landmassOffsetX, offZ = NovigenConfig.landmassOffsetZ;
                List<int[]> tiles = new ArrayList<>();
                int mt = 0, co = 0, is = 0, oc = 0, ra = 0, hi = 0;
                for (int x = -24000; x <= 24000; x += 512) {
                    for (int z = -24000; z <= 24000; z += 512) {
                        float cv = NovigenTerrain.continentValue(continents, x + offX, z + offZ);
                        float coast = NovigenTerrain.effectiveCoast(n, cv, x, z);
                        float mask = NovigenMountains.mountainMask(n, x, z) * NovigenTerrain.coastFade(n, x, z, coast);
                        float island = NovigenTerrain.islandField(n, x, z);
                        float rc = continents.getValue(x + offX, z + offZ) + NovigenTerrain.coastRagged(n, x, z);
                        boolean take = false;
                        if (mask > 0.5f && mt < 3) { mt++; take = true; }
                        else if (mask <= 0.0f && coast > 300f && NovigenTerrain.highlandRegion(n, x, z) > 0.45f && hi < 3) { hi++; take = true; } // massifs of the Highland Savanna
                        else if (coast > 10f && rc < -34f && rc > -134f && ra < 2) { ra++; take = true; } // land where the island hills fade in
                        else if (coast > -40f && coast < 120f && co < 3) { co++; take = true; }
                        else if (coast < -24f && island > -9000f && is < 2) { is++; take = true; }
                        else if (coast < -300f && oc < 4) { oc++; take = true; }
                        if (take) tiles.add(new int[] { x - TILE / 2, z - TILE / 2 });
                    }
                }
                tiles.add(new int[] { 1000, 1000 });
                System.out.println("seed " + seed + ": tiles mountain=" + mt + " coast=" + co + " island=" + is + " ocean=" + oc + " island-hill ramp=" + ra + " highland=" + hi);
                try (GpuHeightTile kernel = new GpuHeightTile(gpu, n, NovigenGpuConfig.kernelDefines(true))) {
                    for (int[] tile : tiles) {
                        int count = TILE * TILE;
                        float[] flats = new float[count], lows = new float[count], floods = new float[count], terr = new float[count], dunes = new float[count], temps = new float[count], rains = new float[count], raws = new float[count];
                        Random r = new Random(seed ^ tile[0] * 31L ^ tile[1]);
                        for (int i = 0; i < count; i++) {
                            int wx = tile[0] + (i % TILE), wz = tile[1] + (i / TILE);
                            flats[i] = r.nextFloat() < 0.3f ? 0.0f : r.nextFloat();
                            lows[i] = r.nextFloat() < 0.8f ? 0.0f : r.nextFloat();
                            floods[i] = r.nextFloat() < 0.9f ? 0.0f : r.nextFloat();
                            terr[i] = r.nextFloat() < 0.5f ? 0.0f : (r.nextFloat() < 0.5f ? 1.0f : r.nextFloat());
                            dunes[i] = r.nextFloat() < 0.5f ? 0.0f : (r.nextFloat() < 0.5f ? 1.0f : r.nextFloat());
                            temps[i] = (float) (r.nextDouble() * 1.6 - 0.7);
                            rains[i] = (float) (r.nextDouble() * 1.6 - 0.8);
                            raws[i] = continents.getValue(wx + offX, wz + offZ);
                        }
                        int gx0 = Math.floorDiv(tile[0] + offX - MARGIN, 16), gz0 = Math.floorDiv(tile[1] + offZ - MARGIN, 16);
                        int gx1 = Math.floorDiv(tile[0] + TILE + offX + MARGIN, 16) + 1, gz1 = Math.floorDiv(tile[1] + TILE + offZ + MARGIN, 16) + 1;
                        int gridW = gx1 - gx0 + 1, gridH = gz1 - gz0 + 1;
                        float[] grid = new float[gridW * gridH];
                        for (int gz = 0; gz < gridH; gz++) for (int gx = 0; gx < gridW; gx++) grid[gz * gridW + gx] = NovigenTerrain.gridContinent(continents, gx0 + gx, gz0 + gz);
                        int[] g = kernel.heights(tile[0], tile[1], TILE, sea, flats, lows, floods, terr, dunes, temps, rains, raws, NovigenRivers.columns(n, continents, tile[0], tile[1], TILE, TILE), grid, gx0, gz0, gridW, offX, offZ);
                        for (int i = 0; i < count; i++) {
                            int wx = tile[0] + (i % TILE), wz = tile[1] + (i / TILE);
                            int cpu = NovigenTerrain.computeHeight(n, continents, wx, wz, sea, flats[i], lows[i], floods[i], terr[i], dunes[i], (double) temps[i], (double) rains[i]);
                            float coast = NovigenTerrain.effectiveCoast(n, NovigenTerrain.continentValue(continents, wx + offX, wz + offZ), wx, wz);
                            if (NovigenMountains.mountainMask(n, wx, wz) * NovigenTerrain.coastFade(n, wx, wz, coast) > 0.0f) mountainCols++;
                            if (coast < 0.0f) oceanCols++;
                            if (coast > 0.0f && NovigenTerrain.highlandMask(n, wx, wz, temps[i]) > 0.5f) highlandCols++;
                            if (coast < -24.0f && NovigenTerrain.islandField(n, wx, wz) > -9000f) islandCols++;
                            if (coast >= 0.0f && coast < 230.0f) coastCols++;
                            float w = NovigenTerrain.islandHillWeight(raws[i] + NovigenTerrain.coastRagged(n, wx, wz));
                            if (coast > 0.0f && w > 0.0f && w < 1.0f) rampCols++;
                            if (coast > -NovigenTerrain.SKERRY_REACH && coast < 160.0f && NovigenTerrain.rockyRidgeStrength(n, wx, wz, temps[i]) > 0.0f) rockyCols++;
                            if (cpu != g[i]) {
                                mismatches++;
                                worst = Math.max(worst, Math.abs(cpu - g[i]));
                                if (mismatches <= 5) System.out.println("mismatch at (" + wx + "," + wz + "): cpu=" + cpu + " gpu=" + g[i]);
                            }
                        }
                        total += count;
                    }
                }
            }
            System.out.println("HEIGHT columns " + total + ": mismatches " + mismatches + ", worst difference " + worst + " blocks");
            System.out.println("HEIGHT coverage: mountain " + mountainCols + ", sea " + oceanCols + ", island-field sea " + islandCols + ", coast strip " + coastCols
                    + ", island-hill ramp land " + rampCols
                    + ", rocky coast " + rockyCols + ", Highland Savanna " + highlandCols);
            assertTrue(mountainCols > 10_000 && oceanCols > 10_000 && coastCols > 5_000, "the tiles do not cover mountains, sea and coast enough to prove anything");
            assertTrue(highlandCols > 10_000, "the tiles do not cover the Highland Savanna enough to prove anything");
            assertTrue(rockyCols > 2_000, "the tiles do not cover Rocky Ridges coasts enough to prove anything");
            assertEquals(0L, mismatches, "GPU heights differ from computeHeight, see the HEIGHT lines");
        }
    }
}
