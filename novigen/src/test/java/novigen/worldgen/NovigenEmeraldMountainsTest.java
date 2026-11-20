package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import novigen.util.OpenSimplexNoise;

/** Emerald Mountains: a cold-only biome class, present in a fair share of the cold ranges, with terrain that climbs steadily. */
class NovigenEmeraldMountainsTest {
    @Test
    void neverInWarmClimates() {
        OpenSimplexNoise n = new OpenSimplexNoise(3L);
        for (int x = 0; x < 20000; x += 97) {
            for (int z = 0; z < 20000; z += 101) {
                assertFalse(NovigenMountains.isEmeraldMountains(n, x, z, 0.0));
                assertFalse(NovigenMountains.isEmeraldMountains(n, x, z, 0.4));
            }
        }
    }

    @Test
    void coversAFairShareOfColdRanges() {
        OpenSimplexNoise n = new OpenSimplexNoise(11L);
        int emerald = 0;
        int total = 0;
        for (int x = 0; x < 40000; x += 61) {
            for (int z = 0; z < 40000; z += 67) {
                total++;
                if (NovigenMountains.isEmeraldMountains(n, x, z, -0.4)) emerald++;
            }
        }
        double share = (double) emerald / total;
        assertTrue(share > 0.10 && share < 0.60, "emerald share of cold ground " + share);
    }

    @Test
    void terrainClimbsWithoutCliffSteps() {
        OpenSimplexNoise n = new OpenSimplexNoise(5L);
        float worst = 0f;
        for (int z = 0; z < 20000; z += 1300) {
            float prev = -1f;
            for (int x = 0; x < 20000; x++) {
                float m = NovigenMountains.mountainMask(n, x, z);
                float e = m > 0f ? NovigenMountains.mountainElevation(n, x, z, m, 0.0f, -0.4, 0.1) : 0f;
                if (x > 0) worst = Math.max(worst, Math.abs(e - prev));
                prev = e;
            }
        }
        assertTrue(worst < 25f, "largest height step between neighbouring blocks " + worst);
    }

    @Test
    void lavaTunnelsStayInTheDeepBand() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(21L));
        int minY = -64;
        int inBand = 0;
        for (int x = 0; x < 600; x += 2) {
            for (int z = 0; z < 600; z += 2) {
                for (int y = minY; y <= minY + NovigenCaveField.LAVA_TUNNEL_TOP + 6; y++) {
                    if (field.lavaTunnel(x, y, z, minY)) {
                        assertTrue(y >= minY + NovigenCaveField.FLOOR_MARGIN && y <= minY + NovigenCaveField.LAVA_TUNNEL_TOP, "tunnel outside the band at y " + y);
                        inBand++;
                    }
                }
            }
        }
        assertTrue(inBand > 0, "no lava tunnel found");
    }
}
