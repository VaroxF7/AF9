package me.cortex.voxy.client.compat;

/** Replacement for Sodium's ColorSRGB / MC's ARGB.linearToSrgbChannel helpers. */
public final class ColorSRGB {
    private ColorSRGB() {}

    public static float srgbToLinear(int v) {
        float c = (v & 0xFF) / 255.0f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
    }

    public static int linearToSrgbChannel(float c) {
        c = Math.max(0.0f, Math.min(1.0f, c));
        float s = c <= 0.0031308f ? c * 12.92f : (float) (1.055 * Math.pow(c, 1.0 / 2.4) - 0.055);
        return Math.round(s * 255.0f);
    }

    /** Returns packed ABGR (a<<24 | b<<16 | g<<8 | r). */
    public static int linearToSrgb(float r, float g, float b, int a) {
        return (a << 24) | (linearToSrgbChannel(b) << 16) | (linearToSrgbChannel(g) << 8) | linearToSrgbChannel(r);
    }
}
