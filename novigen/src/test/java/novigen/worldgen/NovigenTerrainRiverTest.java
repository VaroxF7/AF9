package novigen.worldgen;

import org.junit.jupiter.api.Test;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;
import novigen.util.OpenSimplexNoise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NovigenTerrainRiverTest {

    @Test
    void riverChannelHasReasonableCoverageAcrossSeeds() {
        long[] seeds = { 12345L, -987654321L, 424242L };
        for (long seed : seeds) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            int total = 0;
            int riverSamples = 0;
            for (int x = -2000; x <= 2000; x += 25) {
                for (int z = -2000; z <= 2000; z += 25) {
                    total++;
                    if (NovigenTerrain.riverChannel(noise, x, z) > 0.5f) {
                        riverSamples++;
                    }
                }
            }
            double fraction = (double) riverSamples / total;
            assertTrue(
                    fraction >= 0.005 && fraction <= 0.10,
                    "Expected river coverage in [0.5%, 10%] for seed " + seed + ", got " + (fraction * 100.0) + "%");
        }
    }

    @Test
    void riversNeverSplitMountains() {
        NoiseGenerator noise = new OpenSimplexNoise(20260401L);
        int riverPointsChecked = 0;
        for (int x = -3000; x <= 3000; x += 16) {
            for (int z = -3000; z <= 3000; z += 16) {
                float channel = NovigenTerrain.riverChannel(noise, x, z);
                if (channel > 0.5f) {
                    riverPointsChecked++;
                    float mMask = NovigenTerrain.mountainMask(noise, x, z);
                    assertEquals(
                            0.0f,
                            mMask,
                            1e-5f,
                            "Mountain mask must be 0 in river channel at (" + x + ", " + z + ")");
                }
            }
        }
        assertTrue(riverPointsChecked > 20, "Expected to find river points in sample grid, found " + riverPointsChecked);
    }

    @Test
    void riverBanksHaveSmoothValleySlopes() {
        long seed = 777777L;
        NoiseGenerator noise = new OpenSimplexNoise(seed);
        ContinentalNoise continents = new ContinentalNoise(seed);
        int seaLevel = 63;

        int maxRiverAdjacentStep = 0;
        int checkedRiverBanks = 0;

        for (int x = -1500; x <= 1500; x += 12) {
            for (int z = -1500; z <= 1500; z += 12) {
                float channel = NovigenTerrain.riverChannel(noise, x, z);
                if (channel > 0.05f) {
                    checkedRiverBanks++;
                    int hCenter = NovigenTerrain.computeHeight(noise, continents, x, z, seaLevel);
                    int hRight = NovigenTerrain.computeHeight(noise, continents, x + 1, z, seaLevel);
                    int hDown = NovigenTerrain.computeHeight(noise, continents, x, z + 1, seaLevel);
                    maxRiverAdjacentStep = Math.max(maxRiverAdjacentStep, Math.abs(hCenter - hRight));
                    maxRiverAdjacentStep = Math.max(maxRiverAdjacentStep, Math.abs(hCenter - hDown));
                }
            }
        }

        assertTrue(checkedRiverBanks > 50, "Expected sufficient river/bank samples, found " + checkedRiverBanks);
        assertTrue(
                maxRiverAdjacentStep <= 10, // rivers are now up to 8 deep, so a bank can step a little more
                "Expected smooth per-block height transitions in/around rivers (<= 10), got " + maxRiverAdjacentStep);
    }
}
