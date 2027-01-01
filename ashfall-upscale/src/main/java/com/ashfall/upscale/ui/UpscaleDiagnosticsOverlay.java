package com.ashfall.upscale.ui;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.pipeline.UpscalerManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * Native-resolution HUD / F3 diagnostics overlay rendered via Minecraft 26.4 {@link GuiGraphicsExtractor}.
 * Displays active backend (FSR 4 ML / FSR 3.1 / DLSS SR / DLAA / Pure Vulkan Fallback),
 * {@code renderW x renderH -> displayW x displayH}, jitter phases, Ashfall-LOD depth linkage,
 * and rolling GPU dispatch latency in milliseconds.
 */
public final class UpscaleDiagnosticsOverlay {

    private UpscaleDiagnosticsOverlay() {
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || (mc.gui != null && mc.gui.hud != null && mc.gui.hud.isHidden())) {
            return;
        }
        boolean f3Visible = mc.debugEntries != null && mc.debugEntries.isOverlayVisible();
        if (!UpscaleConfig.showHudDiagnostics() && !f3Visible) {
            return;
        }

        UpscalerManager.DiagnosticsSnapshot snap = UpscalerManager.get().diagnosticsSnapshot();
        List<String> lines = formatOverlayLines(snap);
        Font font = mc.font;

        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, font.width(line));
        }

        int x = 6;
        int y = f3Visible ? 150 : 6;
        int lineHeight = font.lineHeight + 2;
        int boxHeight = lines.size() * lineHeight + 6;

        graphics.fill(x - 3, y - 3, x + maxWidth + 6, y + boxHeight - 3, 0x9910141A);
        for (int i = 0; i < lines.size(); i++) {
            int color = (i == 0) ? 0xFF7CE8FF : 0xFFE6EDF3;
            graphics.text(font, lines.get(i), x, y + i * lineHeight, color, true);
        }
    }

    public static List<String> formatOverlayLines(UpscalerManager.DiagnosticsSnapshot snap) {
        String header = "Ashfall Upscale [" + snap.providerName() + "]";
        String resLine = String.format(
                "Res: %dx%d -> %dx%d (%s, %d%%)",
                snap.renderWidth(), snap.renderHeight(),
                snap.displayWidth(), snap.displayHeight(),
                snap.quality().displayName(),
                snap.quality().renderScalePercent()
        );
        String timingLine = String.format(
                "Dispatch: %.2f ms | Jitter: Halton(%d) | LOD Depth: %s | DynEnt: %d",
                snap.dispatchMs(),
                snap.jitterPhaseCount(),
                snap.lodDepthLinked() ? "Fused" : "Vanilla",
                snap.trackedEntities()
        );
        if (snap.note().isEmpty()) {
            return List.of(header, resLine, timingLine);
        }
        return List.of(header, resLine, timingLine, "Note: " + snap.note());
    }
}
