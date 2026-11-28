package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import novigen.util.OpenSimplexNoise;

/** The Caves and Cliffs style cave rules: a believable share of cave, entrances that reach the surface, dry inland caves. */
class NovigenCaveFieldTest {
    private static final int MIN_Y = -96;
    private static final int SURFACE = 100;

    @Test
    void caveShareAndEntrancesAreInARealisticRange() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(12345L));
        long cave = 0;
        long total = 0;
        for (int x = 0; x < 400; x += 2) {
            for (int z = 0; z < 400; z += 2) {
                for (int y = MIN_Y; y <= SURFACE; y += 2) {
                    total++;
                    if (field.isCave(x, y, z, SURFACE, MIN_Y)) cave++;
                }
            }
        }
        double share = (double) cave / total;
        assertTrue(share > 0.03 && share < 0.16, "cave share " + share);

        int open = 0;
        int columns = 0;
        for (int x = 0; x < 1000; x++) {
            for (int z = 0; z < 1000; z++) {
                columns++;
                if (field.isCave(x, SURFACE - 1, z, SURFACE, MIN_Y)) open++;
            }
        }
        double openShare = (double) open / columns;
        assertTrue(openShare > 0.001 && openShare < 0.05, "surface openings " + openShare);
    }

    @Test
    void nothingIsCarvedInTheRoofOrNearBedrock() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(7L));
        for (int x = 0; x < 150; x++) {
            for (int z = 0; z < 150; z++) {
                for (int y = MIN_Y; y < MIN_Y + NovigenCaveField.FLOOR_MARGIN; y++) {
                    assertEquals(false, field.isCave(x, y, z, SURFACE, MIN_Y));
                }
            }
        }
    }

    @Test
    void aquifersAreMostlyDry() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(99L));
        long wet = 0;
        long n = 0;
        for (int x = 0; x < 512; x += 3) {
            for (int z = 0; z < 512; z += 3) {
                for (int y = NovigenCaveField.LAVA_LEVEL + 1; y < 60; y += 3) {
                    n++;
                    int f = field.fluidAt(x, y, z, 99L);
                    if (f == NovigenCaveField.WATER) wet++;
                }
            }
        }
        assertTrue((double) wet / n < 0.12, "flooded share " + (double) wet / n);
    }

    @Test
    void fluidNeverFloatsOverAir() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(5L));
        for (int x = 0; x < 400; x += 3) {
            for (int z = 0; z < 400; z += 3) {
                boolean airSeen = false;
                for (int y = -63; y < 80; y++) {
                    int f = field.fluidAt(x, y, z, 5L);
                    if (f == NovigenCaveField.AIR) airSeen = true;
                    else if (airSeen) throw new AssertionError("fluid over air at " + x + "," + y + "," + z);
                }
            }
        }
    }

    @Test
    void lavaTunnelsAreThinWindingAndOnlyNearTheWorldFloor() {
        NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(2024L));
        long tunnel = 0;
        long total = 0;
        for (int x = 0; x < 600; x++) {
            for (int z = 0; z < 600; z++) {
                total++;
                if (field.isLavaTunnel(x, MIN_Y + 16, z, MIN_Y)) tunnel++;
                assertEquals(false, field.isLavaTunnel(x, MIN_Y + 3, z, MIN_Y));
                assertEquals(false, field.isLavaTunnel(x, MIN_Y + 40, z, MIN_Y));
            }
        }
        double share = (double) tunnel / total;
        assertTrue(share > 0.01 && share < 0.25, "lava tunnel share " + share);
    }

    @Test
    void aReusedFieldAnswersLikeAFreshOneInAnyOrder() {
        // real chunks ask a whole column bottom to top with one field per thread, SeedGen only the entrance zone of scattered columns:
        // both must get the same caves, so no answer may depend on what the field was asked before
        OpenSimplexNoise noise = new OpenSimplexNoise(31L);
        NovigenCaveField reused = new NovigenCaveField(noise);
        java.util.Random r = new java.util.Random(5L);
        int caves = 0;
        for (int i = 0; i < 60_000; i++) {
            // clusters of near columns (shared lattice samples) between far jumps (slots taken over), negative coordinates included
            int base = (i / 500) % 7 * 1013 - 3000;
            int x = base + r.nextInt(48), z = -base + r.nextInt(48);
            int surface = 70 + r.nextInt(60);
            int y = i % 2 == 0 ? surface - r.nextInt(NovigenCaveField.ENTRANCE_DEPTH + 1) : MIN_Y + r.nextInt(surface - MIN_Y + 1);
            boolean answer = reused.isCave(x, y, z, surface, MIN_Y);
            assertEquals(new NovigenCaveField(noise).isCave(x, y, z, surface, MIN_Y), answer, "cave at " + x + "," + y + "," + z);
            assertEquals(new NovigenCaveField(noise).fluidAt(x, y, z, 31L), reused.fluidAt(x, y, z, 31L), "fluid at " + x + "," + y + "," + z);
            if (answer) caves++;
        }
        assertTrue(caves > 500, "the sample should hold caves, saw " + caves);
    }

    @Test
    void caveDepthCutoffFadesInSmoothly() {
        assertEquals(0f, NovigenCaveField.depthCutoff(0));
        assertEquals(0f, NovigenCaveField.depthCutoff(13));
        assertEquals(1f, NovigenCaveField.depthCutoff(26));
        assertEquals(1f, NovigenCaveField.depthCutoff(80));
        assertTrue(NovigenCaveField.depthCutoff(20) > 0.2f && NovigenCaveField.depthCutoff(20) < 0.8f);
    }
}
