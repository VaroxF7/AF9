package com.ashfall.lod.render;

import java.util.Locale;

/** Average time the LOD takes on the render thread per frame, by step. */
final class Timing {

    static final int UPLOAD = 0;
    static final int SELECT = 1;
    static final int MASK = 2;
    static final int HORIZON = 3;
    static final int DRAWS = 4;
    private static final String[] NAMES = {"upload", "detail", "mask", "hills", "draws"};
    /** The average reaches back over about this many frames. */
    private static final double FRAMES = 200;

    private final long[] current = new long[NAMES.length];
    private final double[] average = new double[NAMES.length];
    private long last;
    private int frames;

    void start() {
        if (last != 0) {
            frames++;
            double weight = 1 / Math.min(FRAMES, frames);
            for (int i = 0; i < current.length; i++) {
                average[i] += (current[i] - average[i]) * weight;
                current[i] = 0;
            }
        }
        last = System.nanoTime();
    }

    /** Counts the time since the last call for a step. */
    void step(int step) {
        long now = System.nanoTime();
        current[step] += now - last;
        last = now;
    }

    @Override
    public String toString() {
        double total = 0;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            total += average[i];
            out.append(i == 0 ? "" : ", ").append(NAMES[i]).append(String.format(Locale.ROOT, " %.2f", average[i] / 1e6));
        }
        return String.format(Locale.ROOT, "CPU %.2f ms per frame (%s)", total / 1e6, out);
    }
}
