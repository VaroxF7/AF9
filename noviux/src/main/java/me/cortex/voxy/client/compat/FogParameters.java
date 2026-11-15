package me.cortex.voxy.client.compat;

/** Replacement for Sodium's FogParameters (only the values Voxy reads). */
public record FogParameters(float red, float green, float blue, float alpha, float environmentalStart, float environmentalEnd) {
    public static final FogParameters NONE = new FogParameters(0, 0, 0, 0, 1e30f, 1e30f);
}
