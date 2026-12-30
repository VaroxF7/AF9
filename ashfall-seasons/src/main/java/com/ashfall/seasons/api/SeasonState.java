package com.ashfall.seasons.api;

/**
 * Immutable snapshot of the world's current seasonal calendar position.
 */
public record SeasonState(
        Season season,
        SubSeason subSeason,
        int dayOfSubSeason,
        int daysPerSubSeason,
        float yearProgress,
        long totalDays
) {
    public static final SeasonState DEFAULT = new SeasonState(
            Season.SPRING, SubSeason.EARLY_SPRING, 1, 8, 0.0f, 0L);

    /** Smooth seasonal thermal phase in {@code [-1, +1]}: {@code +1} at Mid Summer, {@code -1} at Mid Winter. */
    public float thermalPhase() {
        // Year starts at Early Spring (0.0); Mid Summer is ~0.375; Mid Winter is ~0.875
        double angle = (yearProgress - 0.125) * Math.PI * 2.0;
        return (float) Math.sin(angle);
    }
}
