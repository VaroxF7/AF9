package com.dtteam.dynamictrees.utility;

import net.minecraft.util.RandomSource;

/**
 * Just a few math helper functions.
 *
 * @author ferreusveritas
 */
public class MathUtils {

    /**
     * The three clamps Minecraft had before 26.4. Unlike {@link Math#clamp} they do not throw when {@code min} is
     * bigger than {@code max}, which happens here: a branch can already be thicker than its species allows.
     */
    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }


    /**
     * Selects a random direction weighted from the given probability map.
     *
     * @param random  An instance of {@link RandomSource}.
     * @param distMap The probability map.
     * @return A random direction.
     */
    public static int selectRandomFromDistribution(final RandomSource random, final int[] distMap) {
        int distSize = 0;

        for (int j : distMap) {
            distSize += j;
        }

        if (distSize <= 0) {
            //System.err.println("Warning: Zero sized distribution");
            return -1;
        }

        int rnd = random.nextInt(distSize) + 1;

        for (int i = 0; i < 6; i++) {
            if (rnd > distMap[i]) {
                rnd -= distMap[i];
            } else {
                return i;
            }
        }

        return 0;
    }

    public static float shortDegreesDist(float ang1, float ang2) {
        final float max = 360.0f;
        final float da = (ang2 - ang1) % max;
        return 2 * da % max - da;
    }

    public static float angleDegreesInterpolate(float ang1, float ang2, float t) {
        return ang1 + shortDegreesDist(ang1, ang2) * t;
    }

    public static int randomBetween(RandomSource random, int min, int max) {
        if (min == max) {
            return min;
        }
        return min + random.nextInt(1 + max - min);
    }

}