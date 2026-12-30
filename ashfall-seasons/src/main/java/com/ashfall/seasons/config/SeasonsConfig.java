package com.ashfall.seasons.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuration for standalone {@code ashfall_seasons}.
 */
public final class SeasonsConfig {

    public static final ModConfigSpec SPEC;

    public static int daysPerSubSeason = 8;
    public static String startSubSeason = "early_spring";
    public static boolean enableSeasonalSnowline = true;
    public static boolean enableCropGrowthModifiers = true;
    public static boolean enableHudOverlay = true;
    public static boolean enableAshfallTerrainSoftIntegration = true;

    private static final ModConfigSpec.IntValue CFG_DAYS_PER_SUB;
    private static final ModConfigSpec.ConfigValue<String> CFG_START_SUB;
    private static final ModConfigSpec.BooleanValue CFG_SNOWLINE;
    private static final ModConfigSpec.BooleanValue CFG_CROPS;
    private static final ModConfigSpec.BooleanValue CFG_HUD;
    private static final ModConfigSpec.BooleanValue CFG_TERRAIN_COMPAT;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Ashfall Seasons calendar and climate settings.").push("calendar");
        CFG_DAYS_PER_SUB = b.comment("Number of Minecraft days per sub-season (12 sub-seasons per year).")
                .defineInRange("daysPerSubSeason", 8, 1, 365);
        CFG_START_SUB = b.comment("Starting sub-season on day 0 (e.g. early_spring, mid_summer, early_autumn, early_winter).")
                .define("startSubSeason", "early_spring");
        b.pop();

        b.comment("Gameplay & visual climate modifiers.").push("climate");
        CFG_SNOWLINE = b.comment("Shift alpine snowlines seasonally.").define("enableSeasonalSnowline", true);
        CFG_CROPS = b.comment("Apply seasonal crop growth multipliers.").define("enableCropGrowthModifiers", true);
        CFG_HUD = b.comment("Render lightweight season indicator on client HUD.").define("enableHudOverlay", true);
        CFG_TERRAIN_COMPAT = b.comment("Enable optional soft integration with ashfall_terrain when installed.")
                .define("enableAshfallTerrainSoftIntegration", true);
        b.pop();

        SPEC = b.build();
    }

    private SeasonsConfig() {}

    public static void loadFromSpec() {
        daysPerSubSeason = CFG_DAYS_PER_SUB.get();
        startSubSeason = CFG_START_SUB.get();
        enableSeasonalSnowline = CFG_SNOWLINE.get();
        enableCropGrowthModifiers = CFG_CROPS.get();
        enableHudOverlay = CFG_HUD.get();
        enableAshfallTerrainSoftIntegration = CFG_TERRAIN_COMPAT.get();
    }
}
