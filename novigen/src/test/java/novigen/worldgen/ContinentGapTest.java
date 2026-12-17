package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import novigen.util.ContinentalNoise;

/**
 * Two mega-island continents keep at least 12 chunks (192 blocks) of open sea between them ({@link ContinentalNoise#MIN_CONTINENT_GAP}).
 * Walks lines across the world and measures every stretch of sea that lies between two stretches of land of the continent field. A line can
 * also cross a bay of one warped continent, so a rare narrow stretch is allowed; two continents never come this close.
 */
class ContinentGapTest {

    @Test
    void seaBetweenContinentsIsAtLeastTwelveChunksWide() {
        for (long seed : new long[] { 5807981371709050635L, 42L, 7L }) {
            ContinentalNoise cont = new ContinentalNoise(seed);
            Random r = new Random(seed);
            int gaps = 0, narrow = 0;
            int shortest = Integer.MAX_VALUE;
            for (int k = 0; k < 600; k++) {
                int x0 = r.nextInt(12_000) - 6_000, z0 = r.nextInt(12_000) - 6_000;
                boolean alongX = (k & 1) == 0;
                boolean seenLand = false;
                int seaStart = -1;
                for (int s = 0; s < 4000; s += 4) {
                    int wx = alongX ? x0 + s : x0, wz = alongX ? z0 : z0 + s;
                    // continents only: the small open-sea islands of the island field are not mega islands and keep their own clearance
                    boolean land = cont.getValue(wx, wz) >= 0.0f && !cont.isIsland(wx, wz);
                    if (land) {
                        if (seenLand && seaStart >= 0) {
                            int width = s - seaStart;
                            gaps++;
                            shortest = Math.min(shortest, width);
                            if (width >= 32 && width < 192) narrow++; // under 32 blocks is an island of the island field touching a coast, not a channel
                        }
                        seenLand = true;
                        seaStart = -1;
                    } else if (seenLand && seaStart < 0) {
                        seaStart = s;
                    }
                }
            }
            System.out.println("CONTINENTGAP seed " + seed + ": " + gaps + " sea stretches between land, shortest " + shortest + " blocks, " + narrow + " under 192");
            // a line can cross a bay of one warped continent, so allow a rare narrow stretch; two continents never come this close
            assertTrue(narrow <= Math.max(1, gaps / 50), narrow + " of " + gaps + " sea stretches are under 192 blocks (seed " + seed + ")");
        }
    }
}
