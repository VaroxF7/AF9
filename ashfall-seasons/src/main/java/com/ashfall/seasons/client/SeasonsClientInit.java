package com.ashfall.seasons.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

import com.ashfall.seasons.api.ISeasonApi;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.climate.AshfallSeasonService;
import com.ashfall.seasons.config.SeasonsConfig;

/**
 * Client-only entry point for Ashfall Seasons rendering a lightweight seasonal HUD badge
 * via Minecraft 26.4 {@link GuiGraphicsExtractor} and {@link RegisterHudLayersEvent}.
 */
@Mod(value = ISeasonApi.MOD_ID, dist = Dist.CLIENT)
public final class SeasonsClientInit {

    private static final Identifier HUD_LAYER_ID =
            Identifier.fromNamespaceAndPath(ISeasonApi.MOD_ID, "season_hud");

    public SeasonsClientInit(IEventBus modBus, ModContainer modContainer) {
        modBus.addListener(this::onRegisterHudLayers);
    }

    private void onRegisterHudLayers(RegisterHudLayersEvent event) {
        event.registerAbove(VanillaHudLayers.HOTBAR, HUD_LAYER_ID, this::renderSeasonHud);
    }

    private void renderSeasonHud(GuiGraphicsExtractor graphics) {
        if (!SeasonsConfig.enableHudOverlay) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        SeasonState state = AshfallSeasonService.INSTANCE.getCurrentState();
        Font font = mc.font;
        String label = formatBadge(state);
        int color = switch (state.season()) {
            case SPRING -> 0xFF8BE066;
            case SUMMER -> 0xFFFFD866;
            case AUTUMN -> 0xFFE68A3C;
            case WINTER -> 0xFFA6D8FF;
        };
        graphics.text(font, label, 6, 6, color, true);
    }

    private static String formatBadge(SeasonState state) {
        String pretty = state.subSeason().id().replace('_', ' ');
        return Character.toUpperCase(pretty.charAt(0)) + pretty.substring(1)
                + " (Day " + state.dayOfSubSeason() + "/" + state.daysPerSubSeason() + ")";
    }
}
