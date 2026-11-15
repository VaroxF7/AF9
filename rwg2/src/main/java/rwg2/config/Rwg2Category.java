package rwg2.config;

/**
 * Categories matching GT:NH 2.9 Realistic World Gen 2 configuration sections.
 */
public enum Rwg2Category {
    SETTINGS("Features", "Feature toggles read during chunk generation."),
    CONTINENTAL("Continental", "Continent, ocean, and island geometry for RWG2 Smooth worlds."),
    CLIMATE_BANDS("Climate Bands", "Optional north-south temperature and east-west humidity bands (disabled by default)."),
    LANDMARKS("Landmarks", "Landmark centerpiece and decoration chances."),
    MIGRATION("Migration", "Expert biome and landmass placement offsets for migrating worlds."),
    DEBUG("Debug", "Worldgen diagnostics and logging options.");

    private final String displayName;
    private final String description;

    Rwg2Category(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }
}
