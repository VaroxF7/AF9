package com.af9.core.ai;

/**
 * atan2 from a table of 256 x 256 directions, exact to about a third of a degree. From AI Improvements by BuiltBrokenModding (MIT, licenses/AI-Improvements-MIT.txt),
 * with the nearest entry in place of the one below, which halves the error.
 */
final class FastAtan2 {

    private static final int SIZE = 256;
    private static final float[] TABLE = new float[SIZE * SIZE];

    static {
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) TABLE[y * SIZE + x] = (float) Math.atan2(y, x);
        }
    }

    private FastAtan2() {}

    /** The angle in radians, -PI to PI. */
    static float atan2(double y, double x) {
        double absX = Math.abs(x), absY = Math.abs(y);
        double scale = (SIZE - 1) / Math.max(absX, absY);
        float angle = TABLE[(int) (absY * scale + 0.5) * SIZE + (int) (absX * scale + 0.5)];
        if (x < 0.0) angle = (float) Math.PI - angle;
        return y < 0.0 ? -angle : angle;
    }
}
