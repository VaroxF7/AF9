package novigen.client;

import net.minecraft.client.gui.screens.Screen;
import novigen.client.gui.NovigenSettingsPanel;
import novigen.client.gui.NovigenSettingsScreen;

/**
 * The client-only part of the public API. It lives apart from {@link novigen.api.NovigenApi} on purpose: NovigenApi is loaded on a dedicated server
 * (the mod id and version are read from it), and a class whose methods return {@link Screen} makes the JVM verifier load that client class, which
 * Forge refuses on a server, so the whole mod failed to load there.
 */
public final class NovigenClientApi {

    private NovigenClientApi() {}

    /**
     * Creates a standalone full-screen settings menu for Novigen, returning to {@code parent} on close.
     */
    public static Screen createSettingsScreen(Screen parent) {
        return new NovigenSettingsScreen(parent);
    }

    /**
     * Recolours one lightmap entry while the camera is in an ice cave, a vibrant cavern or under the sea. For a mod that brings its own overworld effects (Noviux, for its clouds): call it from
     * {@code adjustLightmapColors}, because only one mod's effects can be registered for a dimension.
     */
    public static void adjustLightmap(float partialTicks, int blockLevel, int skyLevel, org.joml.Vector3f colors) {
        CaveAtmosphere.adjustLightmap(partialTicks, blockLevel, skyLevel, colors);
        OceanAtmosphere.adjustLightmap(partialTicks, blockLevel, skyLevel, colors);
    }

    /**
     * Creates an embeddable Novigen settings panel/page that Noviux can mount inside its own screen
     * at any bounds (x, y, width, height).
     */
    public static NovigenSettingsPanel createSettingsPanel(int x, int y, int width, int height) {
        return new NovigenSettingsPanel(x, y, width, height);
    }
}
