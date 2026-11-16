package novigen.worldgen;

import org.junit.jupiter.api.Test;
import novigen.util.NoiseGenerator;
import novigen.util.OpenSimplexNoise;

import static org.junit.jupiter.api.Assertions.assertTrue;

class NovigenMountainTiersTest {

    @Test
    void mountainsAreRareAndGreatRangesExist() {
        long[] seeds = { 12345L, -987654321L, 424242L };
        for (long seed : seeds) {
            NoiseGenerator noise = new OpenSimplexNoise(seed);
            int total = 0;
            int mountain = 0;
            int maxHeight = Integer.MIN_VALUE;
            for (int x = -12000; x <= 12000; x += 60) {
                for (int z = -12000; z <= 12000; z += 60) {
                    total++;
                    if (NovigenMountains.mountainMask(noise, x, z) > 0.3f) mountain++;
                    maxHeight = Math.max(maxHeight, NovigenTerrain.computeHeight(noise, null, x, z, 63));
                }
            }
            double fraction = (double) mountain / total;
            assertTrue(fraction > 0.02 && fraction < 0.5,
                    "mountain coverage should be between 2% and 50% for seed " + seed + ", got " + fraction * 100.0 + "%");
            assertTrue(maxHeight >= 190, "a great range should exist within 12000 blocks for seed " + seed + ", highest " + maxHeight);
            assertTrue(maxHeight <= 350, "peaks stay near the build limit for seed " + seed + ", highest " + maxHeight);
        }
    }
}
