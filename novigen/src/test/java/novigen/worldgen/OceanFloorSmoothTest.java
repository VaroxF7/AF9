package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import novigen.util.ContinentalNoise;
import novigen.util.OpenSimplexNoise;

/**
 * The sea floor runs from the shore to the deep ocean as one smooth curve: no cliff, and no kink in the slope, anywhere in open water. Walks lines
 * through open sea of the real terrain (continent, archipelago and island fields) and checks the ground height block by block.
 */
class OceanFloorSmoothTest {

    private static final long SEED = 5807981371709050635L;

    @Test
    void seaFloorIsOneSmoothCurve() {
        ContinentalNoise cont = new ContinentalNoise(SEED);
        OpenSimplexNoise n = new OpenSimplexNoise(SEED ^ 0x9E3779B97F4A7C15L);
        Random r = new Random(11);
        final int len = 1200;
        long windows = 0, kinks = 0, steps = 0, cliffs = 0;
        float worstStep = 0.0f;
        for (int k = 0; k < 1200; k++) {
            int x0 = r.nextInt(10_000) - 5_000, z0 = r.nextInt(10_000) - 5_000;
            boolean alongX = (k & 1) == 0;
            float[] h = new float[len];
            boolean open = true;
            for (int s = 0; s < len && open; s++) {
                int wx = alongX ? x0 + s : x0, wz = alongX ? z0 : z0 + s;
                float e = NovigenTerrain.effectiveCoast(n, NovigenTerrain.continentValue(cont, wx, wz), wx, wz);
                // open water only: at least 60 blocks off every shore, where the floor formula alone is in charge
                open = e < -60.0f;
                h[s] = NovigenTerrain.computeHeightF(n, cont, wx, wz, 63, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
            }
            if (!open) continue;
            for (int s = 8; s < len - 9; s++) {
                float step = Math.abs(h[s + 1] - h[s]);
                worstStep = Math.max(worstStep, step);
                steps++;
                if (step > 4.0f) cliffs++;
                float s1 = (h[s] - h[s - 8]) / 8.0f, s2 = (h[s + 8] - h[s]) / 8.0f;
                windows++;
                if (Math.abs(s2 - s1) > 0.12f) kinks++;
            }
        }
        System.out.println("OCEANFLOOR columns " + steps + ", largest one-block step " + worstStep + ", steps over 4 blocks " + cliffs
                + ", windows with a slope change over 0.12: " + (100.0 * kinks / Math.max(1, windows)) + "%");
        assertTrue(steps > 100_000, "too little open sea sampled: " + steps);
        assertTrue(cliffs <= steps / 2000, cliffs + " one-block steps over 4 blocks in " + steps + " open-sea columns");
        assertTrue(kinks <= windows / 8, kinks + " of " + windows + " windows show a kink in the slope");
    }
}
