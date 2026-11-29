package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import novigen.util.OpenSimplexNoise;

/** The Caves and Cliffs style cave rules: a believable share of cave, entrances that reach the surface, dry inland caves. */
class NovigenCaveFieldTest {
    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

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
        System.out.println("cave share " + share);
        assertTrue(share > 0.03 && share < 0.25, "cave share " + share);

        int open = 0;
        int columns = 0;
        for (int x = 0; x < 1000; x++) {
            for (int z = 0; z < 1000; z++) {
                columns++;
                if (field.isCave(x, SURFACE - 1, z, SURFACE, MIN_Y)) open++;
            }
        }
        double openShare = (double) open / columns;
        System.out.println("surface openings " + openShare);
        assertTrue(openShare > 0.0005 && openShare < 0.08, "surface openings " + openShare);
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
    void fluidAlwaysHasARockWallInsteadOfAnOpenSide() {
        // a fluid column next to a column of open cave air at the same height was a bare vertical sheet of lava or water: the rim must be rock
        for (long seed : new long[] {5L, 99L, 31L}) {
            NovigenCaveField field = new NovigenCaveField(new OpenSimplexNoise(seed));
            int lavaChecked = 0;
            for (int x = -300; x < 300; x++) {
                for (int z = -300; z < 300; z++) {
                    for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                        int bx = x + d[0];
                        int bz = z + d[1];
                        for (int y = -96; y < 80; y += 1) {
                            if (field.isFluidDam(x, y, z, seed)) continue;
                            int fa = field.fluidAt(x, y, z, seed);
                            if (fa == NovigenCaveField.AIR) continue;
                            if (fa == NovigenCaveField.LAVA) lavaChecked++;
                            if (field.fluidAt(bx, y, bz, seed) == NovigenCaveField.AIR && !field.isFluidDam(bx, y, bz, seed)) {
                                throw new AssertionError("open fluid side at " + x + "," + y + "," + z + " seed " + seed);
                            }
                        }
                    }
                }
            }
            assertTrue(lavaChecked > 0, "no lava sampled");
        }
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

}
