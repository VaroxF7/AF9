package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HorizonTest {

    private static final int CELL = 8;
    private static final int EDGE = 64;

    @Test
    void directionsGrowWithTheAngle() {
        double last = -1;
        for (int i = 0; i < 1000; i++) {
            double angle = i / 1000.0 * 2 * Math.PI;
            double direction = Horizon.direction(Math.cos(angle), Math.sin(angle));
            assertTrue(direction > last && direction < 1, "angle " + angle);
            last = direction;
        }
    }

    @Test
    void aHillHidesWhatIsBehindAndBelow() {
        Horizon horizon = new Horizon();
        horizon.reset(0, 70, 0);
        for (int z = -160; z < 160; z += CELL) {
            assertFalse(horizon.add(100, z, CELL, 100));
        }
        // The hill is 30 blocks higher than the eye at about 100 blocks, so at 300 blocks everything up to about 150 is hidden.
        assertEquals(155, horizon.hiddenBelow(300, -16, 32), 8);
        assertEquals(Double.NEGATIVE_INFINITY, horizon.hiddenBelow(-300, -16, 32));
        assertEquals(Double.NEGATIVE_INFINITY, horizon.hiddenBelow(-16, -16, 32));
    }

    @Test
    void flatGroundHidesWhatIsBelowItself() {
        Horizon horizon = new Horizon();
        horizon.reset(4, 66, 4);
        for (int ring = 0; ring < 40; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                int dz = ring - Math.abs(dx);
                horizon.add(dx * CELL, dz * CELL, CELL, 64);
                horizon.add(dx * CELL, -dz * CELL, CELL, 64);
            }
        }
        double hidden = horizon.hiddenBelow(320, -16, 32);
        assertTrue(hidden < 64 && hidden > 60, "hidden below " + hidden);
    }

    @Test
    void theEyeCanBeInsideTheGround() {
        Horizon horizon = new Horizon();
        horizon.reset(4, 40, 4);
        assertTrue(horizon.add(0, 0, CELL, 64));
        assertFalse(horizon.add(0, 0, CELL, 39));
        assertFalse(horizon.add(16, 0, CELL, 64));
    }

    /** Whatever is called hidden must not be reached by any straight line over the ground. */
    @Test
    void nothingVisibleIsHidden() {
        Random random = new Random(7);
        int hiddenAreas = 0;
        for (int round = 0; round < 40; round++) {
            double[][] ground = new double[EDGE][EDGE];
            double rough = 5 + random.nextInt(60);
            double waveX = 5 + random.nextDouble() * 10;
            double waveZ = 5 + random.nextDouble() * 10;
            for (int z = 0; z < EDGE; z++) {
                for (int x = 0; x < EDGE; x++) {
                    ground[z][x] = Math.round(64 + rough * Math.sin(x / waveX) * Math.cos(z / waveZ) + random.nextInt(4));
                }
            }
            double eyeX = (20 + random.nextInt(24) + random.nextDouble()) * CELL;
            double eyeZ = (20 + random.nextInt(24) + random.nextDouble()) * CELL;
            int cellX = (int) eyeX / CELL;
            int cellZ = (int) eyeZ / CELL;
            double eyeY = ground[cellZ][cellX] + 1.6 + random.nextInt(3) * 20;
            Horizon horizon = new Horizon();
            horizon.reset(eyeX, eyeY, eyeZ);
            List<int[]> cells = new ArrayList<>();
            for (int z = 0; z < EDGE; z++) {
                for (int x = 0; x < EDGE; x++) {
                    cells.add(new int[] {x, z});
                }
            }
            cells.sort(Comparator.comparingInt(cell -> Math.abs(cell[0] - cellX) + Math.abs(cell[1] - cellZ)));
            for (int[] cell : cells) {
                double below = horizon.hiddenBelow(cell[0] * CELL, cell[1] * CELL, CELL);
                if (below > ground[cell[1]][cell[0]]) {
                    hiddenAreas++;
                }
                if (below > Double.NEGATIVE_INFINITY) {
                    for (int ray = 0; ray < 8; ray++) {
                        double x = (cell[0] + random.nextDouble()) * CELL;
                        double z = (cell[1] + random.nextDouble()) * CELL;
                        assertTrue(isBlocked(ground, eyeX, eyeY, eyeZ, x, below - 0.01, z), "round " + round + " cell " + cell[0] + " " + cell[1]);
                    }
                }
                assertFalse(horizon.add(cell[0] * CELL, cell[1] * CELL, CELL, ground[cell[1]][cell[0]]));
            }
        }
        assertTrue(hiddenAreas > 1000, "hidden areas: " + hiddenAreas);
    }

    private static boolean isBlocked(double[][] ground, double eyeX, double eyeY, double eyeZ, double x, double y, double z) {
        int steps = 20000;
        for (int i = 0; i < steps; i++) {
            double t = i / (double) steps;
            double px = eyeX + (x - eyeX) * t;
            double pz = eyeZ + (z - eyeZ) * t;
            if (eyeY + (y - eyeY) * t <= ground[(int) pz / CELL][(int) px / CELL] + 1.0E-3) {
                return true;
            }
        }
        return false;
    }
}
