package com.ashfall.seasons.api;

import java.util.Locale;

/**
 * Twelve fine-grained sub-seasons (3 per macro season) enabling smooth seasonal temperature,
 * snowline, rainfall, crop growth, and foliage transitions.
 */
public enum SubSeason {
    EARLY_SPRING(Season.SPRING, "early_spring", 0.0f),
    MID_SPRING(Season.SPRING, "mid_spring", 1.0f / 12.0f),
    LATE_SPRING(Season.SPRING, "late_spring", 2.0f / 12.0f),
    EARLY_SUMMER(Season.SUMMER, "early_summer", 3.0f / 12.0f),
    MID_SUMMER(Season.SUMMER, "mid_summer", 4.0f / 12.0f),
    LATE_SUMMER(Season.SUMMER, "late_summer", 5.0f / 12.0f),
    EARLY_AUTUMN(Season.AUTUMN, "early_autumn", 6.0f / 12.0f),
    MID_AUTUMN(Season.AUTUMN, "mid_autumn", 7.0f / 12.0f),
    LATE_AUTUMN(Season.AUTUMN, "late_autumn", 8.0f / 12.0f),
    EARLY_WINTER(Season.WINTER, "early_winter", 9.0f / 12.0f),
    MID_WINTER(Season.WINTER, "mid_winter", 10.0f / 12.0f),
    LATE_WINTER(Season.WINTER, "late_winter", 11.0f / 12.0f);

    private static final SubSeason[] VALUES = values();

    private final Season season;
    private final String id;
    private final float yearStartFraction;

    SubSeason(Season season, String id, float yearStartFraction) {
        this.season = season;
        this.id = id;
        this.yearStartFraction = yearStartFraction;
    }

    public Season season() {
        return season;
    }

    public String id() {
        return id;
    }

    public float yearStartFraction() {
        return yearStartFraction;
    }

    public String translationKey() {
        return "subseason.ashfall_seasons." + id;
    }

    public SubSeason next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }

    public static SubSeason byIndex(int idx) {
        return VALUES[Math.floorMod(idx, VALUES.length)];
    }

    public static SubSeason byId(String name) {
        if (name == null) return EARLY_SPRING;
        String lower = name.toLowerCase(Locale.ROOT).trim();
        for (SubSeason ss : VALUES) {
            if (ss.id.equals(lower)) return ss;
        }
        return EARLY_SPRING;
    }
}
