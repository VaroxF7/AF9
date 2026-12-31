package com.ashfall.terrain.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.ModList;
import com.ashfall.terrain.api.TerraApi;

/**
 * Draws the Terra version label (X.X.X: Full release.Patches.HotFix) on the Minecraft start menu ({@link TitleScreen}).
 */
public final class TerraTitleBranding {

    private TerraTitleBranding() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TerraTitleBranding::onScreenRender);
    }

    static String resolveDisplayVersion() {
        return ModList.get()
                .getModContainerById(TerraApi.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse(TerraApi.VERSION);
    }

    private static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof TitleScreen screen)) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String label = "Terra " + resolveDisplayVersion();
        int x = screen.width - font.width(label) - 4;
        int y = screen.height - 20;
        event.getGuiGraphics().text(font, label, x, y, 0xFFE6E6E6, true);
    }
}
