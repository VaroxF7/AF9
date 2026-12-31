package com.ashfall.terrain.client;

import net.minecraft.client.gui.screens.Screen;
import com.ashfall.terrain.client.gui.TerraSettingsPanel;
import com.ashfall.terrain.client.gui.TerraSettingsScreen;

/**
 * The client-only part of the public API. It lives apart from {@link com.ashfall.terrain.api.TerraApi} on purpose: TerraApi is loaded on a dedicated server
 * (the mod id and version are read from it), and a class whose methods return {@link Screen} makes the JVM verifier load that client class, which
 * NeoForge refuses on a server, so the whole mod failed to load there.
 */
public final class TerraClientApi {

    private TerraClientApi() {}

    /**
     * Creates a standalone full-screen settings menu for Terra, returning to {@code parent} on close.
     */
    public static Screen createSettingsScreen(Screen parent) {
        return new TerraSettingsScreen(parent);
    }

    /**
     * Creates an embeddable Terra settings panel/page that the LOD mod can mount inside its own screen
     * at any bounds (x, y, width, height).
     */
    public static TerraSettingsPanel createSettingsPanel(int x, int y, int width, int height) {
        return new TerraSettingsPanel(x, y, width, height);
    }
}
