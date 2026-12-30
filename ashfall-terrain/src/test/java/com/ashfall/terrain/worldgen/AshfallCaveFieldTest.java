package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.OpenSimplexNoise;

/** The Caves and Cliffs style cave rules: a believable share of cave, entrances that reach the surface, dry inland caves. */
class AshfallCaveFieldTest {
    private static final int MIN_Y = -64;
    private static final int SURFACE = 100;

    @Test
    void caveShareAndEntrancesAreInARealisticRange() {
        AshfallCaveField field = new AshfallCaveField(new OpenSimplexNoise(12345L));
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
        assertTrue(share > 0.03 && share < 0.12, "cave share " + share);

        int open = 0;
        int columns = 0;
        for (int x = 0; x < 1000; x++) {
            for (int z = 0; z < 1000; z++) {
                columns++;
                if (field.isCave(x, SURFACE - 1, z, SURFACE, MIN_Y)) open++;
            }
        }
        double openShare = (double) open / columns;
        assertTrue(openShare > 0.002 && openShare < 0.05, "surface openings " + openShare);
    }

    @Test
    void nothingIsCarvedInTheRoofOrNearBedrock() {
        AshfallCaveField field = new AshfallCaveField(new OpenSimplexNoise(7L));
        for (int x = 0; x < 150; x++) {
            for (int z = 0; z < 150; z++) {
                for (int y = MIN_Y; y < MIN_Y + AshfallCaveField.FLOOR_MARGIN; y++) {
                    assertEquals(false, field.isCave(x, y, z, SURFACE, MIN_Y));
                }
            }
        }
    }

    @Test
    void aquifersAreMostlyDry() {
        AshfallCaveField field = new AshfallCaveField(new OpenSimplexNoise(99L));
        long wet = 0;
        long n = 0;
        for (int x = 0; x < 512; x += 3) {
            for (int z = 0; z < 512; z += 3) {
                for (int y = AshfallCaveField.LAVA_LEVEL + 1; y < 60; y += 3) {
                    n++;
                    int f = field.fluidAt(x, y, z, 99L);
                    if (f == AshfallCaveField.WATER) wet++;
                }
            }
        }
        assertTrue((double) wet / n < 0.12, "flooded share " + (double) wet / n);
    }

    @Test
    void fluidNeverFloatsOverAir() {
        AshfallCaveField field = new AshfallCaveField(new OpenSimplexNoise(5L));
        for (int x = 0; x < 400; x += 3) {
            for (int z = 0; z < 400; z += 3) {
                boolean airSeen = false;
                for (int y = -63; y < 80; y++) {
                    int f = field.fluidAt(x, y, z, 5L);
                    if (f == AshfallCaveField.AIR) airSeen = true;
                    else if (airSeen) throw new AssertionError("fluid over air at " + x + "," + y + "," + z);
                }
            }
        }
    }

    @Test
    void lavaTunnelsAreThinWindingAndOnlyNearTheWorldFloor() {
        AshfallCaveField field = new AshfallCaveField(new OpenSimplexNoise(2024L));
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
    void caveDepthCutoffFadesInSmoothly() {
        assertEquals(0f, AshfallCaveField.depthCutoff(0));
        assertEquals(0f, AshfallCaveField.depthCutoff(13));
        assertEquals(1f, AshfallCaveField.depthCutoff(26));
        assertEquals(1f, AshfallCaveField.depthCutoff(80));
        assertTrue(AshfallCaveField.depthCutoff(20) > 0.2f && AshfallCaveField.depthCutoff(20) < 0.8f);
    }
}
