package novigen.api;

import java.util.List;

import novigen.config.NovigenCategory;
import novigen.config.NovigenConfig;
import novigen.config.SettingEntry;

/**
 * Public integration API for external mods (such as the upcoming Noviux mod)
 * to open or embed Novigen's GT:NH 2.9 settings page and read/update config.
 */
public final class NovigenApi {

    public static final String MOD_ID = "novigen";

    /** Semantic version in X.X.X format: Full release.Patches.HotFix. */
    public static final String VERSION = "0.1.0-release.1";

    private NovigenApi() {}

    public static List<SettingEntry<?>> getAllSettings() {
        return NovigenConfig.getAllEntries();
    }

    public static List<SettingEntry<?>> getSettingsByCategory(NovigenCategory category) {
        return NovigenConfig.getEntries(category);
    }

    public static void resetAllToGtnh29Defaults() {
        NovigenConfig.resetAll();
        NovigenConfig.saveToSpec();
    }

    public static void saveSettings() {
        NovigenConfig.saveToSpec();
    }
}
