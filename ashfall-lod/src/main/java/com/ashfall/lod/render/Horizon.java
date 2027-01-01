package com.ashfall.lod.render;

import java.util.Arrays;

/**
 * Knows how high the terrain in front reaches in every direction, so that what lies behind hills or under the ground can be
 * left out.
 *
 * <p>Everything has to come in from near to far. The steepest line of sight that the ground blocks is kept per direction;
 * whatever stays below that line is hidden. In doubt something counts as visible.
 */
final class Horizon {

    /** Ground that hides nothing. */
    static final short NO_GROUND = Short.MIN_VALUE;
    private static final int DIRECTIONS = 2048;

    /** To see what the picture is without it. */
    static boolean off = Boolean.getBoolean("ashfall.lod.drawHidden");

    private final float[] slopes = new float[DIRECTIONS];
    private double eyeX;
    private double eyeY;
    private double eyeZ;

    void reset(double x, double y, double z) {
        eyeX = x;
        eyeY = y;
        eyeZ = z;
        Arrays.fill(slopes, Float.NEGATIVE_INFINITY);
    }

    /**
     * @param x    lower corner of a square area
     * @param z    lower corner of a square area
     * @param size edge length of the area
     * @return everything in the area below this height is hidden
     */
    double hiddenBelow(double x, double z, double size) {
        double dx = x + size / 2 - eyeX;
        double dz = z + size / 2 - eyeZ;
        double radius = size * 0.7072;
        double square = dx * dx + dz * dz;
        if (off || square <= radius * radius * 1.01) {
            return Double.NEGATIVE_INFINITY;
        }
        // The tangents to a circle around the area.
        double turn = radius / Math.sqrt(square - radius * radius);
        int from = (int) (direction(dx + dz * turn, dz - dx * turn) * DIRECTIONS);
        int to = (int) (direction(dx - dz * turn, dz + dx * turn) * DIRECTIONS);
        if (to < from) {
            to += DIRECTIONS;
        }
        float lowest = Float.POSITIVE_INFINITY;
        for (int i = from; i <= to; i++) {
            float slope = slopes[i & DIRECTIONS - 1];
            if (slope < lowest) {
                lowest = slope;
                if (slope == Float.NEGATIVE_INFINITY) {
                    return Double.NEGATIVE_INFINITY;
                }
            }
        }
        double away = Math.sqrt(square);
        return eyeY + lowest * (lowest > 0 ? away - radius : away + radius);
    }

    /**
     * Adds ground that is solid up to a height in a whole square area.
     *
     * @return whether the eye itself is inside that ground
     */
    boolean add(double x, double z, double size, double height) {
        double radius = size / 2;
        double dx = x + radius - eyeX;
        double dz = z + radius - eyeZ;
        double square = dx * dx + dz * dz;
        if (square <= radius * radius * 1.01) {
            return height > eyeY && Math.abs(dx) <= radius && Math.abs(dz) <= radius;
        }
        // Every line of sight that touches the circle inside the area is above the area at that place.
        double nearest = Math.sqrt(square - radius * radius);
        double rise = height - eyeY;
        float slope = (float) (rise > 0 ? rise / Math.sqrt(square) : rise / nearest);
        double turn = radius / nearest;
        // Only directions that are covered from end to end.
        int from = (int) Math.ceil(direction(dx + dz * turn, dz - dx * turn) * DIRECTIONS);
        int to = (int) (direction(dx - dz * turn, dz + dx * turn) * DIRECTIONS) - 1;
        if (to - from < -DIRECTIONS / 2) {
            to += DIRECTIONS;
        }
        for (int i = from; i <= to; i++) {
            int at = i & DIRECTIONS - 1;
            if (slopes[at] < slope) {
                slopes[at] = slope;
            }
        }
        return false;
    }

    /** @return a number from 0 to 1 that grows with the angle from the x axis towards the z axis */
    static double direction(double x, double z) {
        double along = x / (Math.abs(x) + Math.abs(z));
        return z >= 0 ? (1 - along) / 4 : (3 + along) / 4;
    }
}
