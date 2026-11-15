package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.seedgen.voxy.SeedFill;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Locale;

/**
 * SeedGen progress line on the HUD while it generates chunks (like Distant Horizons' generation indicator): chunks done / planned and chunks per second.
 * Shown only while the count is moving, hidden when idle. Client side only, reads counters SeedGen already keeps.
 */
public final class SeedGenHud {
    private SeedGenHud() {}

    private static long lastDone = -1, lastChangeNanos, windowStartNanos, windowStartDone;
    private static double rate;

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        if (!VoxyConfig.CONFIG.seedgenIndicator) return;
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.options.renderDebug || mc.player == null) return;
        long[] progress = SeedFill.hudProgress();
        long now = System.nanoTime();
        if (progress == null) {
            lastDone = -1;
            return;
        }
        long done = progress[0], planned = progress[1];
        if (lastDone < 0 || done < lastDone) {
            lastDone = done;
            lastChangeNanos = now;
            windowStartNanos = now;
            windowStartDone = done;
            rate = 0;
        } else if (done != lastDone) {
            lastDone = done;
            lastChangeNanos = now;
        }
        //rate over a sliding one second window
        if (now - windowStartNanos >= 1_000_000_000L) {
            rate = (done - windowStartDone) * 1.0e9 / (now - windowStartNanos);
            windowStartNanos = now;
            windowStartDone = done;
        }
        if (now - lastChangeNanos > 3_000_000_000L) return;//idle: nothing is being generated right now
        String text = String.format(Locale.ROOT, "SeedGen: %,d / %,d chunks (%,.0f/s)", done, Math.max(planned, done), rate);
        var g = event.getGuiGraphics();
        var font = mc.font;
        int x = (g.guiWidth() - font.width(text)) / 2;
        g.drawString(font, text, x, 6, 0xFFFFFF, true);
    }
}
