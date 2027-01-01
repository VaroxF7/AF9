package com.ashfall.terrain.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A config file keeps the values it was written with, so new defaults never reach an existing instance. This moves the continent settings of
 * a ashfall_terrain-common.toml to the current defaults when all five still are one of the sets that earlier versions shipped; anything else is the
 * player's own choice and stays.
 */
public final class ContinentSizeUpgrade {

    private static final String[] KEYS = { "minimumContinentWidth", "maximumContinentWidth", "averageOceanWidth", "minimumOceanWidth",
            "maximumOceanFraction" };
    private static final double[][] SHIPPED = { { 1350, 2200, 700, 450, 0.55 }, { 1350, 2200, 700, 450, 0.4 }, { 2700, 2700, 100, 50, 0.4 },
            { 4500, 5700, 3000, 3000, 1.0 } };
    private static final double[] CURRENT = { 4750, 5450, 3000, 350, 1.0 };

    private ContinentSizeUpgrade() {}

    /** The file's text with the current continent sizes, or the same text when they are not a shipped set. */
    public static String upgrade(String toml) {
        double[] found = new double[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            Matcher m = line(KEYS[i]).matcher(toml);
            if (!m.find()) return toml;
            try {
                found[i] = Double.parseDouble(m.group(2));
            } catch (NumberFormatException e) {
                return toml;
            }
        }
        for (double[] set : SHIPPED) {
            if (!same(found, set)) continue;
            for (int i = 0; i < KEYS.length; i++) toml = line(KEYS[i]).matcher(toml).replaceFirst("$1" + CURRENT[i]);
            return toml;
        }
        return toml;
    }

    private static Pattern line(String key) {
        return Pattern.compile("(?m)^(\\s*" + key + "\\s*=\\s*)([-+0-9.eE]+)");
    }

    private static boolean same(double[] a, double[] b) {
        // the settings screen writes floats, so 0.4 is stored as 0.4000000059604645
        for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 1.0e-4) return false;
        return true;
    }
}
