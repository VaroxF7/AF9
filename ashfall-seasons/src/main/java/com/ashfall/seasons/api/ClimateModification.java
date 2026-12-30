package com.ashfall.seasons.api;

/**
 * Evaluated seasonal climate modifications for a biome/column under a given {@link SeasonState}.
 */
public record ClimateModification(
        String profileId,
        float temperatureOffset,
        float effectiveTemperature,
        float snowfallAltitudeOffset,
        float cropGrowthMultiplier,
        int foliageTintRgb,
        boolean shouldSnowAtElevation
) {}
