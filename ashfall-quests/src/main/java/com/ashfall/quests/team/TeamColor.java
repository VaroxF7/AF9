package com.ashfall.quests.team;

import java.util.Locale;
import java.util.Optional;

/**
 * Standard 16 team colors for chat formatting, sidebar tags, and quest graph accents.
 */
public enum TeamColor {
    WHITE("white", 0xFFFFFF),
    SILVER("silver", 0xAAAAAA),
    GRAY("gray", 0x555555),
    BLACK("black", 0x1A1A1A),
    RED("red", 0xFF5555),
    DARK_RED("dark_red", 0xAA0000),
    GOLD("gold", 0xFFAA00),
    YELLOW("yellow", 0xFFFF55),
    GREEN("green", 0x55FF55),
    DARK_GREEN("dark_green", 0x00AA00),
    AQUA("aqua", 0x55FFFF),
    DARK_AQUA("dark_aqua", 0x00AAAA),
    BLUE("blue", 0x5555FF),
    DARK_BLUE("dark_blue", 0x0000AA),
    LIGHT_PURPLE("light_purple", 0xFF55FF),
    DARK_PURPLE("dark_purple", 0xAA00AA);

    private final String id;
    private final int rgb;

    TeamColor(String id, int rgb) {
        this.id = id;
        this.rgb = rgb;
    }

    public String id() {
        return id;
    }

    public int rgb() {
        return rgb;
    }

    public int argb() {
        return 0xFF000000 | rgb;
    }

    public static Optional<TeamColor> byId(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String norm = name.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        for (TeamColor c : values()) {
            if (c.id.equals(norm)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }
}
