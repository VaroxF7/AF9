package com.ashfall.terrain.util;

/**
 * The parts of 1.20.1's {@code Mth} that the game has since dropped or changed. Terrain has to come out of the same seed exactly as it did there, so the generator
 * uses these: {@code Mth.sin} now rounds to the nearest entry of its table, and {@code Math.clamp}, which took the place of {@code Mth.clamp}, throws where the
 * bounds cross.
 */
public final class GameMath {

    private GameMath() {}

    private static final float[] SIN = new float[65536];

    static {
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2.0 / 65536.0);
    }

    public static float sin(float x) {
        return SIN[(int) (x * 10430.378F) & 65535];
    }

    public static float cos(float x) {
        return SIN[(int) (x * 10430.378F + 16384.0F) & 65535];
    }

    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /** The direction closest to a vector with the ties of 1.20.1: the first of the best in the order down, up, north, south, west, east. */
    public static net.minecraft.core.Direction nearest(int x, int y, int z) {
        net.minecraft.core.Direction nearest = net.minecraft.core.Direction.NORTH;
        int best = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            int along = x * d.getStepX() + y * d.getStepY() + z * d.getStepZ();
            if (along > best) {
                best = along;
                nearest = d;
            }
        }
        return nearest;
    }
}
