package com.ashfall.seasons.api;

import java.util.Locale;

/**
 * The four macro seasons of Ashfall Seasons.
 */
public enum Season {
    SPRING("spring"),
    SUMMER("summer"),
    AUTUMN("autumn"),
    WINTER("winter");

    private final String id;

    Season(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "season.ashfall_seasons." + id;
    }

    public static Season byId(String name) {
        if (name == null) return SPRING;
        String lower = name.toLowerCase(Locale.ROOT).trim();
        for (Season s : values()) {
            if (s.id.equals(lower)) return s;
        }
        return SPRING;
    }
}
