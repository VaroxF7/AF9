package com.ashfall.terrain.client;

import net.minecraft.client.gui.screens.Screen;
import com.ashfall.terrain.client.gui.AshfallSettingsPanel;
import com.ashfall.terrain.client.gui.AshfallSettingsScreen;

/**
 * The client-only part of the public API. It lives apart from {@link com.ashfall.terrain.api.AshfallTerrainApi} on purpose: AshfallTerrainApi is loaded on a dedicated server
 * (the mod id and version are read from it), and a class whose methods return {@link Screen} makes the JVM verifier load that client class, which
 * Forge refuses on a server, so the whole mod failed to load there.
 */
public final class AshfallClientApi {

    private AshfallClientApi() {}

    /**
     * Creates a standalone full-screen settings menu for Novigen, returning to {@code parent} on close.
     */
    public static Screen createSettingsScreen(Screen parent) {
        return new AshfallSettingsScreen(parent);
    }

    /**
     * Creates an embeddable Novigen settings panel/page that Noviux can mount inside its own screen
     * at any bounds (x, y, width, height).
     */
    public static AshfallSettingsPanel createSettingsPanel(int x, int y, int width, int height) {
        return new AshfallSettingsPanel(x, y, width, height);
    }
}
