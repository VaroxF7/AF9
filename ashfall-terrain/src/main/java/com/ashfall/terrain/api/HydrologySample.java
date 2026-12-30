package com.ashfall.terrain.api;

/**
 * Immutable hydrological state at a single world column {@code (blockX, blockZ)}.
 *
 * @param kind          Feature classification ({@link HydrologyKind#NONE} if dry).
 * @param waterSurfaceY World Y of the water surface, or {@link Integer#MIN_VALUE} when dry.
 * @param bedY          World Y of the carved channel/lake bed, or {@link Integer#MIN_VALUE} when dry.
 * @param flowDirIndex  8-way compass direction index {@code 0..7} (N, NE, E, SE, S, SW, W, NW), or {@code -1} if still/none.
 * @param flowDirX      Unit downhill flow vector X component (D-inf / smoothed).
 * @param flowDirZ      Unit downhill flow vector Z component (D-inf / smoothed).
 * @param discharge     Accumulated upstream drainage cells (proxy for volumetric discharge).
 * @param cascade       True on waterfalls and steep rapids.
 */
public record HydrologySample(
        HydrologyKind kind,
        int waterSurfaceY,
        int bedY,
        byte flowDirIndex,
        float flowDirX,
        float flowDirZ,
        float discharge,
        boolean cascade
) {
    public static final HydrologySample NONE = new HydrologySample(
            HydrologyKind.NONE, Integer.MIN_VALUE, Integer.MIN_VALUE, (byte) -1, 0.0f, 0.0f, 0.0f, false);

    public boolean hasWater() {
        return kind != HydrologyKind.NONE && waterSurfaceY != Integer.MIN_VALUE;
    }
}
