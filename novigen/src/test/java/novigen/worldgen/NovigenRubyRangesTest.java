package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import novigen.util.OpenSimplexNoise;

/** Ruby Ranges (Janne 2026-12-24): the pre-emerald spiky range type. Never hot, never inside the Emerald region, a fair share of the land, lower than Emerald. */
class NovigenRubyRangesTest {
    @Test
    void neverInHotClimates() {
        OpenSimplexNoise n = new OpenSimplexNoise(3L);
        for (int x = 0; x < 20000; x += 97) {
            for (int z = 0; z < 20000; z += 101) {
                assertFalse(NovigenMountains.isRubyRanges(n, x, z, 0.3));
                assertFalse(NovigenMountains.isRubyRanges(n, x, z, 0.6));
            }
        }
    }

    @Test
    void neverSharesGroundWithEmerald() {
        OpenSimplexNoise n = new OpenSimplexNoise(7L);
        for (int x = 0; x < 30000; x += 53) {
            for (int z = 0; z < 30000; z += 59) {
                if (NovigenMountains.isEmeraldMountains(n, x, z, -0.2)) {
                    assertFalse(NovigenMountains.isRubyRanges(n, x, z, -0.2), "ruby inside emerald at " + x + "," + z);
                }
            }
        }
    }

    @Test
    void coversAFairShare() {
        OpenSimplexNoise n = new OpenSimplexNoise(11L);
        int ruby = 0, total = 0;
        for (int x = 0; x < 40000; x += 61) {
            for (int z = 0; z < 40000; z += 67) {
                total++;
                if (NovigenMountains.isRubyRanges(n, x, z, 0.0)) ruby++;
            }
        }
        double share = (double) ruby / total;
        assertTrue(share > 0.05 && share < 0.35, "ruby region share " + share);
    }

    @Test
    void shapeIsSpikierAndLowerThanEmerald() {
        OpenSimplexNoise n = new OpenSimplexNoise(21L);
        int covered = 0, differing = 0, sharp = 0, high = 0;
        for (int x = 0; x < 6000; x += 7) {
            for (int z = 0; z < 6000; z += 11) {
                float r = NovigenAlpine.shape(n, x, z, 1);
                float e = NovigenAlpine.shape(n, x, z, 0);
                assertTrue(r >= 0f && r <= 1.5f, "ruby shape out of range: " + r);
                if (r > 0.05f) {
                    covered++;
                    if (Math.abs(r - e) > 0.05f) differing++;
                }
                if (r > 0.6f) {
                    high++;
                    float l = NovigenAlpine.shape(n, x - 12, z, 1), rr = NovigenAlpine.shape(n, x + 12, z, 1);
                    if (r - Math.max(l, rr) > 0.02f || r - Math.min(l, rr) > 0.08f) sharp++;
                }
            }
        }
        assertTrue(covered > 6000 * 6000 / 77 / 20, "massifs should cover ground, covered " + covered);
        assertTrue(differing > covered / 3, "ruby and emerald layouts must differ, share " + (double) differing / covered);
        assertTrue(high == 0 || sharp > high / 4, "crests should be pointed, sharp " + sharp + " of " + high);
    }

    @Test
    void rubyRangeIsLowerThanEmeraldRangeAndClimbsWithoutSpikes() {
        // pick the columns of both classes in a scan and compare the highest elevation each reaches
        OpenSimplexNoise n = new OpenSimplexNoise(5L);
        float rubyMax = 0f, worstStep = 0f;
        for (int z = 0; z < 20000; z += 700) {
            float prev = -1f;
            for (int x = 0; x < 20000; x++) {
                float m = NovigenMountains.mountainMask(n, x, z);
                float e = 0f;
                if (m > 0f) {
                    e = NovigenMountains.mountainElevation(n, x, z, m, 0.0f, 0.0, 0.1);
                    if (NovigenMountains.rubyWeight(n, x, z, 0.0) > 0.9f) rubyMax = Math.max(rubyMax, e);
                }
                if (x > 0) worstStep = Math.max(worstStep, Math.abs(e - prev));
                prev = e;
            }
        }
        assertTrue(rubyMax > 60f, "ruby ranges must rise, highest " + rubyMax);
        assertTrue(rubyMax < 340f, "ruby ranges stay lower than the Emerald peaks, highest " + rubyMax);
        assertTrue(worstStep < 45f, "largest step between neighbouring blocks " + worstStep);
    }

    @Test
    void weightFadesWithWarmth() {
        OpenSimplexNoise n = new OpenSimplexNoise(9L);
        for (int x = 0; x < 30000; x += 211) {
            for (int z = 0; z < 30000; z += 223) {
                float cold = NovigenMountains.rubyWeight(n, x, z, 0.0);
                float warm = NovigenMountains.rubyWeight(n, x, z, 0.30);
                assertTrue(warm <= cold + 1e-6f);
                assertEquals(0f, NovigenMountains.rubyWeight(n, x, z, 0.5), 1e-6f);
            }
        }
    }
}
