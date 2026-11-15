package me.cortex.voxy.client.compat;

/** Replacement for Sodium's ColorMixer.mix: weight (0-255) is the weight of the first colour. */
public final class ColorMixer {
    private ColorMixer() {}

    public static int mix(int c1, int c2, int weight) {
        int w = Math.max(0, Math.min(255, weight));
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = (c1 >>> shift) & 0xFF;
            int b = (c2 >>> shift) & 0xFF;
            out |= (((a * w + b * (255 - w)) / 255) & 0xFF) << shift;
        }
        return out;
    }
}
