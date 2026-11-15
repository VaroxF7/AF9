package rwg2.api;

import java.util.List;

import net.minecraft.client.gui.screens.Screen;
import rwg2.client.gui.Rwg2SettingsPanel;
import rwg2.client.gui.Rwg2SettingsScreen;
import rwg2.config.Rwg2Category;
import rwg2.config.Rwg2Config;
import rwg2.config.SettingEntry;

/**
 * Public integration API for external mods (such as the upcoming Noviux mod)
 * to open or embed Realistic World Gen 2's GT:NH 2.9 settings page and read/update config.
 */
public final class Rwg2Api {

    public static final String MOD_ID = "rwg2";

    private Rwg2Api() {}

    /**
     * Creates a standalone full-screen settings menu for RWG2, returning to {@code parent} on close.
     */
    public static Screen createSettingsScreen(Screen parent) {
        return new Rwg2SettingsScreen(parent);
    }

    /**
     * Creates an embeddable RWG2 settings panel/page that Noviux can mount inside its own screen
     * at any bounds (x, y, width, height).
     */
    public static Rwg2SettingsPanel createSettingsPanel(int x, int y, int width, int height) {
        return new Rwg2SettingsPanel(x, y, width, height);
    }

    public static List<SettingEntry<?>> getAllSettings() {
        return Rwg2Config.getAllEntries();
    }

    public static List<SettingEntry<?>> getSettingsByCategory(Rwg2Category category) {
        return Rwg2Config.getEntries(category);
    }

    public static void resetAllToGtnh29Defaults() {
        Rwg2Config.resetAll();
        Rwg2Config.saveToSpec();
    }

    public static void saveSettings() {
        Rwg2Config.saveToSpec();
    }
}
