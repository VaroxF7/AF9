package com.ashfall.terrain.api;

import java.util.List;

import com.ashfall.terrain.config.TerraCategory;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.config.SettingEntry;

/**
 * Public integration API for external mods (such as the upcoming Noviux mod)
 * to open or embed Terra's GT:NH 2.9 settings page and read/update config.
 */
public final class TerraApi {

    public static final String MOD_ID = "ashfall_terrain";

    /** Semantic version in X.X.X format: Full release.Patches.HotFix. */
    public static final String VERSION = "0.1.0-release.1";

    private TerraApi() {}

    public static List<SettingEntry<?>> getAllSettings() {
        return TerraConfig.getAllEntries();
    }

    public static List<SettingEntry<?>> getSettingsByCategory(TerraCategory category) {
        return TerraConfig.getEntries(category);
    }

    public static void resetAllToGtnh29Defaults() {
        TerraConfig.resetAll();
        TerraConfig.saveToSpec();
    }

    public static void saveSettings() {
        TerraConfig.saveToSpec();
    }
}
