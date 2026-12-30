package com.ashfall.terrain.api;

import java.util.List;

import com.ashfall.terrain.config.AshfallCategory;
import com.ashfall.terrain.config.AshfallConfig;
import com.ashfall.terrain.config.SettingEntry;

/**
 * Public integration API for Ashfall Terrain (settings, metadata, and analytical terrain query access).
 */
public final class AshfallTerrainApi {

    public static final String MOD_ID = "ashfall_terrain";

    /** Semantic version for Ashfall Terrain on Minecraft 26.4.1 NeoForge. */
    public static final String VERSION = "26.4.1-1.0.0";

    private AshfallTerrainApi() {}

    public static ITerrainQueryApi getTerrainQuery() {
        return TerrainQueryRegistry.get();
    }

    public static List<SettingEntry<?>> getAllSettings() {
        return AshfallConfig.getAllEntries();
    }

    public static List<SettingEntry<?>> getSettingsByCategory(AshfallCategory category) {
        return AshfallConfig.getEntries(category);
    }

    public static void resetAllToDefaults() {
        AshfallConfig.resetAll();
        AshfallConfig.saveToSpec();
    }

    public static void saveSettings() {
        AshfallConfig.saveToSpec();
    }
}
