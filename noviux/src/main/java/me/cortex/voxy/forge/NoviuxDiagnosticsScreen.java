package me.cortex.voxy.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Noviux diagnostics: live stats, blocks that were removed from the LOD database, and the recent Noviux warnings/errors. */
public final class NoviuxDiagnosticsScreen extends Screen {
    private final Screen parent;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private final List<Integer> colours = new ArrayList<>();
    private double scroll = 0;
    private long lastRebuild = 0;

    public NoviuxDiagnosticsScreen(Screen parent) {
        super(Component.literal("Noviux diagnostics"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        NoviuxDiagnostics.screenOpen = true;
        int w = 110, h = 20, y = this.height - 28, gap = 6;
        int x0 = this.width / 2 - (3 * w + 2 * gap) / 2;
        this.addRenderableWidget(Button.builder(Component.literal("Copy to clipboard"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(NoviuxDiagnostics.report());
        }).bounds(x0, y, w, h).build());
        this.addRenderableWidget(Button.builder(Component.literal("Clear messages"), b -> {
            NoviuxDiagnostics.clear();
            this.rebuild();
        }).bounds(x0 + w + gap, y, w, h).build());
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
                .bounds(x0 + 2 * (w + gap), y, w, h).build());
        this.rebuild();
    }

    private void add(String text, int colour) {
        for (var seq : this.font.split(Component.literal(text), Math.max(100, this.width - 24))) {
            this.lines.add(seq);
            this.colours.add(colour);
        }
    }

    private void rebuild() {
        this.lastRebuild = System.currentTimeMillis();
        this.lines.clear();
        this.colours.clear();
        boolean recording = me.cortex.voxy.client.config.VoxyConfig.CONFIG.ingestEnabled;
        add("Recording loaded chunks: " + (recording ? "ON" : "OFF  (new terrain gets no LODs, turn on in Video settings > Noviux > Record loaded chunks)"), recording ? 0x66FF66 : 0xFF6666);
        add(" ", 0xFFFFFF);
        add("Live stats (refreshed every 5 s while this screen is open)", 0xFFFFAA);
        var live = NoviuxDiagnostics.liveLines();
        if (live.isEmpty()) add("no stats yet (LODs not rendering?)", 0xAAAAAA);
        for (var l : live) add(l, 0xFFFFFF);
        add(" ", 0xFFFFFF);
        var removed = NoviuxDiagnostics.removed();
        add("Removed blocks in the LOD database (mod removed / id gone): " + removed.size() + " ids", 0xFFFFAA);
        if (removed.isEmpty()) add("none", 0xAAAAAA);
        removed.forEach((k, v) -> add(k + " x" + v, 0xFFFFFF));
        add(" ", 0xFFFFFF);
        var entries = NoviuxDiagnostics.entries();
        add("Noviux warnings and errors (" + entries.size() + " different, newest first)", 0xFFFFAA);
        if (entries.isEmpty()) add("none", 0xAAAAAA);
        var fmt = new java.text.SimpleDateFormat("HH:mm:ss");
        for (var e : entries) {
            String head = "[" + fmt.format(new java.util.Date(e.lastMs)) + "] " + e.level + (e.count > 1 ? " x" + e.count : "") + ": ";
            add(head + e.message, e.level.equals("ERROR") ? 0xFF6666 : 0xFFCC66);
        }
    }

    @Override
    public void tick() {
        if (System.currentTimeMillis() - this.lastRebuild > 2000) this.rebuild();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        this.scroll = Math.max(0, this.scroll - delta * 3);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        g.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);
        int top = 24, bottom = this.height - 36;
        int lh = this.font.lineHeight + 2;
        int visible = Math.max(1, (bottom - top) / lh);
        int maxScroll = Math.max(0, this.lines.size() - visible);
        if (this.scroll > maxScroll) this.scroll = maxScroll;
        int first = (int) this.scroll;
        g.enableScissor(0, top, this.width, bottom);
        for (int i = 0; i < visible && first + i < this.lines.size(); i++) {
            g.drawString(this.font, this.lines.get(first + i), 12, top + i * lh, this.colours.get(first + i), false);
        }
        g.disableScissor();
        if (maxScroll > 0) {
            g.drawString(this.font, "mouse wheel to scroll (" + (first + 1) + "/" + this.lines.size() + ")", this.width - 190, 10, 0xAAAAAA, false);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        NoviuxDiagnostics.screenOpen = false;
        Minecraft.getInstance().setScreen(this.parent);
    }

    @Override
    public void removed() {
        NoviuxDiagnostics.screenOpen = false;
    }
}
