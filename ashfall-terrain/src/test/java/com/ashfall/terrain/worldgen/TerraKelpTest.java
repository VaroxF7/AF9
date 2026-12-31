package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import net.minecraft.SharedConstants;
import com.ashfall.terrain.util.NoiseGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * There is kelp in the seas ({@link TerraSeaLife#grove}): Janne, 2026-12-24, on a version with stalks on 1.5 to 5 % of the floor: "why is there basically no more kelp
 * in the entire oceans". The game itself has them on 5.5 to 8 %.
 */
class TerraKelpTest {
    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63, REACH = 12_000;
    private static final String[] NAMES = {"warm", "lukewarm", "ocean", "cold", "breakaway", "arctic"};
    /** the part of the columns with a stalk in the heart of a forest, as {@link TerraSeaLife} plants them */
    private static final float[] HEART = {0.16f, 0.22f, 0.28f, 0.26f, 0.18f, 0.0f};

    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(SEED);
    }

    private static float stalks(NoiseGenerator noise, int kind, int x, int z) {
        int depth = SEA - source.heightAt(x, z, SEA);
        return TerraSeaLife.stalks(noise, Math.min(kind, TerraSeabed.BREAKAWAY), x, z, TerraSeaLife.grove(source, kind, x, z, depth), HEART[kind]);
    }

    @Test
    void everySeaButTheColdestHasKelpForests() {
        NoiseGenerator noise = source.getTerrainNoise();
        Random r = new Random(11);
        int[] places = new int[6], near = new int[6];
        double[] share = new double[6];
        for (int i = 0; i < 12_000; i++) {
            int x = r.nextInt(2 * REACH) - REACH, z = r.nextInt(2 * REACH) - REACH;
            String id = TerraColumns.biomeId(source.getBiomeAtBlock(x, z));
            if (!id.contains("ocean") && !id.equals("ashfall_terrain:arctic_serene")) continue;
            int kind = TerraSeabed.kindAt(noise, x, z, (float) source.climateAt(x, z)[0]);
            places[kind]++;
            share[kind] += stalks(noise, kind, x, z);
            boolean found = false;
            for (int k = 0; k < 40 && !found; k++) found = stalks(noise, kind, x + r.nextInt(97) - 48, z + r.nextInt(97) - 48) > 0.0f;
            if (found) near[kind]++;
        }
        double[] least = {0.003, 0.045, 0.085, 0.080, 0.025, 0.0}, nearLeast = {0.15, 0.70, 0.85, 0.80, 0.50, 0.0};
        for (int o = 0; o < 6; o++) {
            assertTrue(places[o] > 60, NAMES[o] + ": too few places to tell: " + places[o]);
            double s = share[o] / places[o], n = near[o] / (double) places[o];
            System.out.printf("KELP %-9s on %.1f %% of the floor, some within 48 blocks of %.0f %% of all places%n", NAMES[o], s * 100, n * 100);
            assertTrue(s >= least[o], NAMES[o] + ": kelp on " + s * 100 + " % of the floor");
            assertTrue(s <= 0.16, NAMES[o] + ": no open floor left between the forests, kelp on " + s * 100 + " %");
            assertTrue(n >= nearLeast[o], NAMES[o] + ": no kelp in sight at " + (1 - n) * 100 + " % of all places");
        }
        assertEquals(0.0, share[5], "Arctic Serene is bare on purpose");
    }
}
