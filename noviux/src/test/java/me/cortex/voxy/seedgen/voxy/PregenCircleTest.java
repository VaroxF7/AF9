package me.cortex.voxy.seedgen.voxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * {@code /voxy seedgen pregen <chunks>} takes the TOTAL number of chunks, not a distance, and builds a true circle of that many chunks (not whole 8x8 tiles).
 * These tests count the chunks the circle holds, and check the edge tiles' masks add up to the same circle.
 */
class PregenCircleTest {
    private static long count(long chunks) {
        int reach = SeedFill.radiusFor(chunks) + 1;
        long inside = 0;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) if (SeedFill.insideCircle(chunks, dx, dz)) inside++;
        return inside;
    }

    @Test
    void circleHoldsTheAskedNumberOfChunks() {
        for (long chunks : new long[] {64, 1000, 10_000, 785_398, 3_141_593}) {
            long inside = count(chunks);
            assertTrue(Math.abs(inside - chunks) <= Math.max(8, chunks / 400), chunks + " asked, circle holds " + inside);
        }
    }

    @Test
    void fiveHundredChunkRadiusIsAboutSevenHundredEightyFiveThousandChunks() {
        assertEquals(500, SeedFill.radiusFor(785_398));
        assertEquals(1, SeedFill.radiusFor(1) );
    }

    @Test
    void theCircleIsRoundNotSquare() {
        long chunks = 785_398;
        assertTrue(SeedFill.insideCircle(chunks, 499, 0));
        assertTrue(SeedFill.insideCircle(chunks, 0, -499));
        assertFalse(SeedFill.insideCircle(chunks, 499, 499), "a square's corner is not in a circle");
        assertFalse(SeedFill.insideCircle(chunks, 400, 400));
        assertTrue(SeedFill.insideCircle(chunks, 350, 350));
    }

    @Test
    void tileMasksAddUpToTheSameCircle() {
        long chunks = 20_000;
        int originX = -37, originZ = 1003; // not tile aligned
        int reach = SeedFill.radiusFor(chunks) / 8 + 3;
        int tileX0 = Math.floorDiv(originX, 8), tileZ0 = Math.floorDiv(originZ, 8);
        long viaMasks = 0;
        long wholeTilesOutside = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                long mask = SeedFill.outsideCircleMask(chunks, tileX0 + dx, tileZ0 + dz, originX, originZ);
                viaMasks += 64 - Long.bitCount(mask);
                if (mask == -1L) wholeTilesOutside++;
            }
        }
        long brute = 0;
        for (int x = originX - reach * 8 - 16; x <= originX + reach * 8 + 16; x++)
            for (int z = originZ - reach * 8 - 16; z <= originZ + reach * 8 + 16; z++)
                if (SeedFill.insideCircle(chunks, x - originX, z - originZ)) brute++;
        assertEquals(brute, viaMasks);
        assertTrue(wholeTilesOutside > 0);
    }
}
