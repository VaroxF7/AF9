package com.ashfall.terrain.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import com.ashfall.terrain.api.AshfallTerrainApi;

/**
 * Draws the Ashfall Terrain version label on the Minecraft start menu ({@link TitleScreen})
 * via Minecraft 26.4 {@link net.minecraft.client.gui.GuiGraphicsExtractor}.
 */
public final class AshfallTitleBranding {

    private AshfallTitleBranding() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(AshfallTitleBranding::onScreenRender);
    }

    static String resolveDisplayVersion() {
        return ModList.get()
                .getModContainerById(AshfallTerrainApi.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse(AshfallTerrainApi.VERSION);
    }

    private static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof TitleScreen screen)) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String label = "Ashfall Terrain " + resolveDisplayVersion();
        int x = screen.width - font.width(label) - 4;
        int y = screen.height - 20;
        event.getGuiGraphics().text(font, label, x, y, 0xFFE6E6E6, true);
    }
}
