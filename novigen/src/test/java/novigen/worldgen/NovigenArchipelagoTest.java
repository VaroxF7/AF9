package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import novigen.config.NovigenConfig;
import novigen.util.OpenSimplexNoise;

/**
 * Mega archipelago continents ({@link NovigenArchipelago}): the far sea is left alone, the shore distance is continuous (no step anywhere, for either
 * continent type or the mix), the Sparse share follows the setting, both types are islands with water between them, and the island hills of
 * {@link NovigenTerrain#islandHillWeight} fade in instead of standing up at a line. Pure noise, so it runs in a few seconds.
 */
class NovigenArchipelagoTest {

    private static final OpenSimplexNoise N = new OpenSimplexNoise(5807981371709050635L ^ 0x9E3779B97F4A7C15L);
    private static final float[] SHARES = { 0.0f, 0.4f, 1.0f };

    @Test
    void farSeaIsLeftAlone() {
        Random r = new Random(1);
        for (int i = 0; i < 200_000; i++) {
            int x = r.nextInt(2_000_000) - 1_000_000, z = r.nextInt(2_000_000) - 1_000_000;
            float ac = NovigenArchipelago.REACH - 1.0e-3f - r.nextFloat() * 4000.0f;
            for (float share : SHARES) assertEquals(ac, NovigenArchipelago.coast(N, ac, x, z, share), 0.0f);
        }
    }

    @Test
    void noLandFarOffTheContinent() {
        // the islands of an archipelago reach at most OUTER_REACH blocks out to sea (which keeps 12 chunks of open sea between two continents,
        // see ContinentalNoise.MIN_CONTINENT_GAP), for every type and the mix
        Random r = new Random(2);
        for (int i = 0; i < 400_000; i++) {
            int x = r.nextInt(400_000) - 200_000, z = r.nextInt(400_000) - 200_000;
            float ac = -NovigenArchipelago.OUTER_REACH - 2.0f - r.nextFloat() * 700.0f;
            for (float share : SHARES) {
                float c = NovigenArchipelago.coast(N, ac, x, z, share);
                assertTrue(c < 0.0f, "land at continent distance " + ac + " (" + x + "," + z + ") share " + share + ": " + c);
            }
        }
    }

    @Test
    void shoreDistanceIsContinuous() {
        // Walk lines one block at a time, the continent distance changing a block per block as a real one does. A distance field moves a few
        // blocks per block where the domain warp squeezes it (measured worst 5.6); a seam, a cut-off or a wrong early exit shows as a jump.
        Random r = new Random(3);
        for (float share : SHARES) {
            float worst = 0.0f;
            for (int k = 0; k < 3000; k++) {
                int x0 = r.nextInt(200_000) - 100_000, z0 = r.nextInt(200_000) - 100_000;
                float ac0 = r.nextFloat() * 3400.0f - 1300.0f;
                boolean alongX = (k & 1) == 0;
                float prev = NovigenArchipelago.coast(N, ac0, x0, z0, share);
                for (int s = 1; s < 300; s++) {
                    float c = NovigenArchipelago.coast(N, ac0 + s, alongX ? x0 + s : x0, alongX ? z0 : z0 + s, share);
                    worst = Math.max(worst, Math.abs(c - prev));
                    prev = c;
                }
            }
            System.out.println("ARCHIPELAGO share " + share + ": largest one-block change of the shore distance " + worst);
            assertTrue(worst < 8.0f, "the shore distance jumps by " + worst + " blocks in one block (share " + share + ")");
        }
    }

    @Test
    void isletsStayBelowTheEarlyExit() {
        // normalCoast skips the islet field once the coast distance is over 65: exact only while no islet top comes within smax's k = 10 of it
        Random r = new Random(4);
        float top = -Float.MAX_VALUE;
        for (int i = 0; i < 2_000_000; i++) {
            int x = r.nextInt(2_000_000) - 1_000_000, z = r.nextInt(2_000_000) - 1_000_000;
            float islet = (NovigenArchipelago.hills(N, x, z, 95.0f, 0.0f, 3371.0f) - 0.36f) * 95.0f / (NovigenArchipelago.G * 1.05f)
                    + NovigenArchipelago.fineRagged(N, x, z);
            top = Math.max(top, islet);
        }
        System.out.println("ARCHIPELAGO highest islet " + top);
        assertTrue(top + 10.0f < 65.0f, "an islet reaches " + top + ", too close to the early exit at 65");
    }

    @Test
    void sparseShareFollowsTheSetting() {
        for (float share : new float[] { 0.2f, 0.4f, 0.7f }) {
            long sparse = 0, total = 0;
            for (int x = -60_000; x <= 60_000; x += 400) {
                for (int z = -60_000; z <= 60_000; z += 400) {
                    total++;
                    if (NovigenArchipelago.sparseWeight(N, x, z, share) > 0.5f) sparse++;
                }
            }
            double f = (double) sparse / total;
            System.out.println("ARCHIPELAGO share setting " + share + ": Sparse on " + f + " of the map");
            assertEquals(share, f, 0.08, "Sparse share");
        }
        assertEquals(0.0f, NovigenArchipelago.sparseWeight(N, 123, 456, 0.0f), 0.0f);
        assertEquals(1.0f, NovigenArchipelago.sparseWeight(N, 123, 456, 1.0f), 0.0f);
    }

    @Test
    void bothTypesAreIslandsWithWaterBetween() {
        // in the archipelago belt Normal is mostly land cut by sounds; its heart (1300 blocks in and more) is unbroken mainland, where the mountains
        // rise; Sparse is islands with water between them all the way in
        for (float ac : new float[] { 600.0f, 2500.0f }) {
            long normal = 0, sparse = 0, total = 0;
            for (int x = -20_000; x <= 20_000; x += 97) {
                for (int z = -20_000; z <= 20_000; z += 97) {
                    total++;
                    if (NovigenArchipelago.coast(N, ac, x, z, 0.0f) > 0.0f) normal++;
                    if (NovigenArchipelago.coast(N, ac, x, z, 1.0f) > 0.0f) sparse++;
                }
            }
            double fn = (double) normal / total, fs = (double) sparse / total;
            System.out.println("ARCHIPELAGO land share " + ac + " blocks inland: Normal " + fn + ", Sparse " + fs);
            if (ac < 700.0f) assertTrue(fn > 0.75 && fn < 0.97, "Normal land share in the archipelago belt " + fn);
            else assertEquals(1.0, fn, 0.0, "the heart of a Normal continent is mainland");
            assertTrue(fs > 0.25 && fs < 0.65, "Sparse land share " + fs);
        }
    }

    @Test
    void islandHillsFadeInWithArchipelagos() {
        boolean saved = NovigenConfig.archipelagoContinents;
        try {
            NovigenConfig.archipelagoContinents = false;
            assertEquals(1.0f, NovigenTerrain.islandHillWeight(-24.5f), 0.0f);
            assertEquals(0.0f, NovigenTerrain.islandHillWeight(-23.5f), 0.0f);
            NovigenConfig.archipelagoContinents = true;
            assertEquals(0.0f, NovigenTerrain.islandHillWeight(-24.0f), 0.0f);
            assertEquals(1.0f, NovigenTerrain.islandHillWeight(-144.0f), 0.0f);
            float prev = NovigenTerrain.islandHillWeight(0.0f);
            for (float rc = 0.0f; rc > -200.0f; rc -= 0.5f) {
                float w = NovigenTerrain.islandHillWeight(rc);
                assertTrue(w >= prev && w - prev < 0.01f, "island hill weight must rise smoothly, at " + rc);
                prev = w;
            }
        } finally {
            NovigenConfig.archipelagoContinents = saved;
        }
    }
}
