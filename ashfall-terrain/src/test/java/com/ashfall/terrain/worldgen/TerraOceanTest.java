package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.OpenSimplexNoise;

/** The sea floors ({@link TerraOcean}): each ocean has its depth and its forms, none of them breaks through the water or the bottom of the world, and one turns into the next without a line. */
class TerraOceanTest {

    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63, WORLD_BOTTOM = -96;
    private static final String[] NAMES = {"warm", "lukewarm", "ocean", "cold", "breakaway", "arctic"};
    /** A climate from the middle of each ocean. */
    private static final double[] TEMPS = {0.45, 0.20, 0.0, -0.23, -0.42, -0.60};

    private final ContinentalNoise continents = new ContinentalNoise(SEED);
    private final OpenSimplexNoise noise = new OpenSimplexNoise(SEED ^ 0x9E3779B97F4A7C15L);

    private float coast(int wx, int wz) {
        return TerraTerrain.effectiveCoast(noise, TerraTerrain.continentValue(continents, wx, wz), wx, wz);
    }

    private float floor(int wx, int wz, double temp) {
        return TerraTerrain.seaFloor(noise, wx, wz, SEA, coast(wx, wz), temp);
    }

    @Test
    void everyOceanHasItsOwnDepth() {
        Random r = new Random(5);
        float[][] depths = new float[TEMPS.length][6000];
        for (int got = 0; got < 6000; ) {
            int wx = r.nextInt(200_000) - 100_000, wz = r.nextInt(200_000) - 100_000;
            if (coast(wx, wz) > -420.0f) continue;
            for (int o = 0; o < TEMPS.length; o++) depths[o][got] = SEA - floor(wx, wz, TEMPS[o]);
            got++;
        }
        for (int o = 0; o < TEMPS.length; o++) {
            float[] d = depths[o];
            Arrays.sort(d);
            System.out.printf("OCEAN %-9s depth: shallowest %.0f, tenth %.0f, middle %.0f, nine tenths %.0f, deepest %.0f%n", NAMES[o], d[0], d[600], d[3000], d[5400], d[5999]);
            assertTrue(d[0] >= 4.0f, NAMES[o] + ": the open sea floor comes up to " + d[0] + " blocks under the water");
            assertTrue(SEA - d[5999] > WORLD_BOTTOM + 12, NAMES[o] + ": the floor goes down to the bottom of the world: " + (SEA - d[5999]));
            assertTrue(Math.abs(d[3000] - TerraOcean.DEEP[o]) < 6.0f, NAMES[o] + ": the plain is not where most of the floor lies: " + d[3000]);
            assertTrue(d[5400] >= TerraOcean.BASIN[o] - 12.0f && d[300] <= TerraOcean.SHELF[o] + 8.0f, NAMES[o] + " lacks basins or banks: " + d[5400] + ", " + d[300]);
        }
        assertTrue(depths[3][5999] > 86.0f, "the cold ocean has no canyons: deepest " + depths[3][5999]);
    }

    /** The floor of a block game's sea: most neighbours are level, open ground goes up and down one block at a time, and the drops between the levels are cliffs. */
    @Test
    void theFloorIsCalmWithSuddenCliffs() {
        for (int o = 0; o < TEMPS.length; o++) {
            Random r = new Random(23);
            int level = 0, one = 0, cliff = 0, columns = 0;
            for (int k = 0; k < 3000; k++) {
                int x0 = r.nextInt(100_000) - 50_000, z0 = r.nextInt(100_000) - 50_000;
                if (coast(x0, z0) > -160.0f) continue;
                int a = Math.round(floor(x0, z0, TEMPS[o]));
                for (int s = 1; s < 96; s++) {
                    int b = Math.round(floor(x0 + s, z0, TEMPS[o])), step = Math.abs(b - a);
                    columns++;
                    if (step == 0) level++;
                    else if (step == 1) one++;
                    else if (step >= 3) cliff++;
                    a = b;
                }
            }
            System.out.printf("OCEAN %-9s steps: level %.1f%%, one block %.1f%%, three or more %.2f%%%n", NAMES[o], 100.0f * level / columns, 100.0f * one / columns, 100.0f * cliff / columns);
            assertTrue(level > columns * 0.76f, NAMES[o] + " is too rough: " + level + " of " + columns + " steps are level");
            assertTrue(level + one > columns * 0.96f, NAMES[o] + ": too many high steps");
            assertTrue(cliff > columns / 1000, NAMES[o] + " has no cliffs");
        }
    }

    /** Along the climate the floor changes little by little: a jump would draw a line through the sea where two oceans meet. */
    @Test
    void oceansTurnIntoEachOtherWithoutALine() {
        Random r = new Random(9);
        float worst = 0.0f;
        for (int k = 0; k < 3000; k++) {
            int wx = r.nextInt(200_000) - 100_000, wz = r.nextInt(200_000) - 100_000;
            float coast = coast(wx, wz);
            // cliff coasts and skerries have climate limits of their own
            if (coast > -TerraTerrain.SKERRY_REACH || TerraTerrain.cliffStrength(noise, wx, wz) > 0.0f) continue;
            float last = Float.NaN;
            // the climate moves by about 0.0004 from one block to the next
            for (int i = 0; i <= 3000; i++) {
                float h = TerraTerrain.seaFloor(noise, wx, wz, SEA, coast, 0.40 - i * 0.0004);
                if (i > 0) worst = Math.max(worst, Math.abs(h - last));
                last = h;
            }
            k += 9;
        }
        System.out.println("OCEAN largest step of the floor for one step of the climate: " + worst);
        assertTrue(worst < 1.2f, "the floor jumps by " + worst + " blocks where the climate changes by 0.0004");
    }

    /** From the beach the ground goes down gently, whatever the ocean: no wall at the water's edge except on cliff coasts. */
    @Test
    void theShoreIsNoWall() {
        Random r = new Random(3);
        int columns = 0, steep = 0;
        while (columns < 20_000) {
            int wx = r.nextInt(100_000) - 50_000, wz = r.nextInt(100_000) - 50_000;
            float c = coast(wx, wz);
            if (c >= -1.0f || c < -24.0f || TerraTerrain.cliffStrength(noise, wx, wz) > 0.0f) continue;
            double temp = TEMPS[columns % TEMPS.length];
            if (TerraTerrain.rockyRidgeStrength(noise, wx, wz, temp) > 0.0f) continue;
            float depth = SEA - floor(wx, wz, temp);
            columns++;
            if (depth > 3.0f - c * 0.5f) steep++;
        }
        System.out.println("OCEAN shore columns " + columns + ", deeper than the gentle shore allows: " + steep);
        assertTrue(steep <= columns / 200, steep + " of " + columns + " columns near the shore lie too deep");
    }

    /** Walls and pinnacles are wanted, single towers and holes one block wide are not. */
    @Test
    void theFloorHasNoSpikes() {
        Random r = new Random(17);
        int columns = 0, spikes = 0;
        for (int k = 0; k < 900; k++) {
            int x0 = r.nextInt(100_000) - 50_000, z0 = r.nextInt(100_000) - 50_000;
            if (coast(x0, z0) > -120.0f) continue;
            double temp = TEMPS[k % TEMPS.length];
            float a = floor(x0, z0, temp), b = floor(x0 + 1, z0, temp);
            for (int s = 2; s < 200; s++) {
                float c = floor(x0 + s, z0, temp);
                columns++;
                if (Math.min(Math.abs(b - a), Math.abs(b - c)) > 5.0f && (b - a) * (b - c) > 0.0f) spikes++;
                a = b;
                b = c;
            }
        }
        System.out.println("OCEAN floor columns " + columns + ", lone spikes and holes: " + spikes);
        assertTrue(columns > 30_000, "too little open sea sampled: " + columns);
        assertTrue(spikes <= columns / 5000, spikes + " lone spikes or holes in " + columns + " columns");
    }
}
