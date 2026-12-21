package me.cortex.voxy.forge;

import com.google.common.collect.ImmutableList;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.NormalRenderPipeline;
import me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpact;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.CyclingControl;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.lwjgl.glfw.GLFW;

/** Noviux (the Voxy port) page in Embeddium's video options, plus a keybind that opens that screen. */
public final class NoviuxOptions {
    private NoviuxOptions() {}

    public static final KeyMapping OPEN_KEY = new KeyMapping("key.noviux.open", GLFW.GLFW_KEY_F7, "key.categories.noviux");

    public static final KeyMapping DIAG_KEY = new KeyMapping("key.noviux.diagnostics", GLFW.GLFW_KEY_F9, "key.categories.noviux");

    public static final KeyMapping SNAPSHOT_KEY = new KeyMapping("key.noviux.snapshot", GLFW.GLFW_KEY_F8, "key.categories.noviux");

    private static final OptionStorage<VoxyConfig> STORAGE = new OptionStorage<>() {
        @Override
        public VoxyConfig getData() {
            return VoxyConfig.CONFIG;
        }

        @Override
        public void save() {
            VoxyConfig.CONFIG.save();
        }
    };

    /** set by the 'Open Noviux diagnostics' tick box in the options page, picked up by the next client tick */
    private static volatile boolean OPEN_DIAG_FROM_PAGE = false;

    public enum FadeStyle { OFF, FADE }
    public enum FogMode { FOLLOW, HAZE, VANILLA, OFF }

    private static Component t(String s) {
        return Component.literal(s);
    }

    private static OptionImpl<VoxyConfig, Boolean> tick(String name, String tip, java.util.function.BiConsumer<VoxyConfig, Boolean> set, java.util.function.Function<VoxyConfig, Boolean> get) {
        return OptionImpl.createBuilder(Boolean.class, STORAGE)
                .setName(t(name)).setTooltip(t(tip))
                .setControl(TickBoxControl::new)
                .setBinding(set, get)
                .setImpact(OptionImpact.LOW)
                .build();
    }

    private static OptionImpl<VoxyConfig, Integer> slider(String name, String tip, int min, int max, int step, String unit, java.util.function.BiConsumer<VoxyConfig, Integer> set, java.util.function.Function<VoxyConfig, Integer> get) {
        return OptionImpl.createBuilder(Integer.class, STORAGE)
                .setName(t(name)).setTooltip(t(tip))
                .setControl(o -> new SliderControl(o, min, max, step, v -> t(v + unit)))
                .setBinding(set, get)
                .setImpact(OptionImpact.VARIES)
                .build();
    }

    private static OptionPage buildPage() {
        var lods = new OptionGroup.Builder()
                .add(tick("Enable LODs", "Draw distant terrain beyond the normal render distance.",
                        (c, v) -> c.enableRendering = v, c -> c.enableRendering))
                .add(OptionImpl.createBuilder(Integer.class, STORAGE)
                        .setName(t("LOD render distance")).setTooltip(t("How far LODs are drawn, shown as a chunk render distance like Voxy's own menu (64 to 512 chunks). LODs only show terrain you already loaded or recorded, nothing is generated."))
                        //stored like upstream Voxy: a float in units of the top level LOD, the slider steps are 1/16 of that, displayed as chunks (value * 2): 32..256 = 64..512 chunks
                        .setControl(o -> new SliderControl(o, 32, 256, 1, v -> t((v * 2) + " chunks")))
                        .setBinding((c, v) -> {
                            c.sectionRenderDistance = v / 16f;
                            var vrs = IVoxyRenderSystemHolder.getNullable();
                            if (vrs != null) vrs.setRenderDistance(c.sectionRenderDistance);
                        }, c -> Math.max(32, Math.min(256, Math.round(c.sectionRenderDistance * 16))))
                        .setImpact(OptionImpact.MEDIUM)
                        .build())
                .add(OptionImpl.createBuilder(Integer.class, STORAGE)
                        .setName(t("LOD detail (subdivision size)")).setTooltip(t("Pixels^2 of subdivision size, Voxy's own setting: a LOD node is split into finer ones while it covers more than this many pixels^2 on screen. Smaller is finer detail (and more triangles). Voxy's default is 64, range 28 to 256."))
                        .setControl(o -> new SliderControl(o, 0, 100, 1, v -> t(Integer.toString(Math.round(VoxyConfig.sliderToSubDiv(v))))))
                        .setBinding((c, v) -> c.subDivisionSize = VoxyConfig.sliderToSubDiv(v), c -> VoxyConfig.subDivToSlider(c.subDivisionSize))
                        .setImpact(OptionImpact.HIGH).build())
                .add(tick("Dynamic quality", "Lower the detail when the frame rate is low and raise it when there is room, like Voxy's auto balance.",
                        (c, v) -> c.dynamicQuality = v, c -> c.dynamicQuality))
                .add(slider("Dynamic quality: lower detail below", "Frame rate below which detail is reduced.", 20, 240, 5, " fps",
                        (c, v) -> c.dynamicQualityMinFps = v, c -> c.dynamicQualityMinFps))
                .add(slider("Dynamic quality: raise detail above", "Frame rate above which detail is increased.", 25, 480, 5, " fps",
                        (c, v) -> c.dynamicQualityMaxFps = v, c -> c.dynamicQualityMaxFps))
                .build();

        var fog = new OptionGroup.Builder()
                .add(OptionImpl.createBuilder(FogMode.class, STORAGE)
                        .setName(t("Fog mode")).setTooltip(t("Distance fog (like Distant Horizons, washes the far terrain out toward the sky colour): far terrain fades into the fog and sky colour, with the start, falloff, sky blend and height settings below. Follow vanilla (default): the LODs use the fog vanilla or a fog mod sets (colour, start, end), like Voxy, so colours and shadows stay full and the LOD edge stays sharp. Vanilla fog: vanilla's render distance fog stays on the terrain and the LODs get none. Off: no render distance fog at all. Rebuilds the renderer when changed."))
                        .setControl(o -> new CyclingControl<>(o, FogMode.class, new Component[]{t("Follow vanilla"), t("Distance fog"), t("Vanilla fog"), t("Off")}))
                        .setBinding((c, v) -> {
                            c.followVanillaFog = v == FogMode.FOLLOW;
                            c.useEnvironmentalFog = v == FogMode.HAZE;
                            c.renderVanillaFog = v == FogMode.VANILLA;
                            RenderHolder.INSTANCE.voxy$shutdownRenderer();
                        }, c -> c.followVanillaFog ? FogMode.FOLLOW : c.useEnvironmentalFog ? FogMode.HAZE : c.renderVanillaFog ? FogMode.VANILLA : FogMode.OFF)
                        .setImpact(OptionImpact.VARIES).build())
                .add(slider("Fog start", "Fog mode Distance fog: distance from you where the haze starts, in chunks. Nothing before it, then it builds up to full fog at the edge of the LOD distance. Applies at once.", 4, 64, 1, " chunks",
                        (c, v) -> c.hazeStartChunks = v, c -> Math.max(4, Math.min(64, c.hazeStartChunks))))
                .add(slider("Fog falloff", "Fog mode Distance fog: how the haze builds up after its start. 100% = evenly, higher = clearer for longer and denser far away. Applies at once.", 50, 400, 10, "%",
                        (c, v) -> c.hazeFalloffPercent = v, c -> Math.max(50, Math.min(400, c.hazeFalloffPercent))))
                .add(tick("Fog blends into the sky", "Fog mode Distance fog: above the horizon the fog colour turns into the sky colour, so far terrain melts into the sky instead of a flat horizon band. Overworld-like dimensions only. Applies at once.",
                        (c, v) -> c.hazeSkyBlend = v, c -> c.hazeSkyBlend))
                .add(slider("Fog height thinning", "Fog mode Distance fog: terrain higher than you sits in thinner fog (0% = the same everywhere, 100% = no fog 192 blocks above you), so mountains stand out of the haze like in Distant Horizons. Applies at once.", 0, 100, 5, "%",
                        (c, v) -> c.hazeHeightThinPercent = v, c -> Math.max(0, Math.min(100, c.hazeHeightThinPercent))))
                .build();

        var edge = new OptionGroup.Builder()
                .add(OptionImpl.createBuilder(FadeStyle.class, STORAGE)
                        .setName(t("World edge style")).setTooltip(t("OFF: hard edge. FADE: smooth fade into the sky."))
                        .setControl(o -> new CyclingControl<>(o, FadeStyle.class, new Component[]{t("Off"), t("Fade")}))
                        .setBinding((c, v) -> c.fadeStyle = v.ordinal(), c -> FadeStyle.values()[Math.max(0, Math.min(1, c.fadeStyle))])
                        .setImpact(OptionImpact.LOW).build())
                .add(slider("World edge width", "How wide the fade/dissolve band is, as a percentage of the LOD distance.", 5, 60, 1, "%",
                        (c, v) -> c.fadeBand = v / 100f, c -> Math.round(c.fadeBand * 100f)))
                .build();

        var look = new OptionGroup.Builder()
                .add(slider("Saturation", "Colour saturation of the whole game image (100% = unchanged, a little above looks richer). Without a shader pack only.", 50, 200, 1, "%",
                        (c, v) -> c.saturationPercent = v, c -> Math.max(50, Math.min(200, c.saturationPercent))))
                .add(tick("LOD anti-aliasing (no shaders)", "Smooths jagged and shimmering edges of far terrain (thin lines, block steps) with an edge-aware filter on the LOD image. Only used without a shader pack, packs have their own anti-aliasing. Costs a fraction of a millisecond.",
                        (c, v) -> c.lodAntiAliasing = v, c -> c.lodAntiAliasing))
                .add(tick("Beacon beams in LODs", "Draws the beams of lit beacons out to the LOD distance, widened with distance so they stay visible. A beacon is remembered once it has been loaded and lit, and forgotten when it goes dark or is broken. With a shader pack the beams end at the normal view limit.",
                        (c, v) -> c.beaconBeams = v, c -> c.beaconBeams))
                .build();

        var pregen = new OptionGroup.Builder()
                .add(OptionImpl.createBuilder(Boolean.class, STORAGE)
                        .setName(t("Pregenerate chunks in the LOD radius"))
                        .setTooltip(t("Off by default. When on, the integrated server generates (or loads) chunks in a growing ring around you, out to the LOD render distance, so their LODs exist. It only generates chunks, backs off when the server is slow or you are building, and stops by itself once every chunk inside the LOD radius exists (it continues if you move away or raise the distance). Status: "
                                + String.valueOf(FarFeeder.status() == null ? "off" : FarFeeder.status())))
                        .setControl(TickBoxControl::new)
                        .setBinding((c, v) -> { c.farGeneration = v; if (v) FarFeeder.reset(); }, c -> c.farGeneration)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(slider("Pregenerator chunks per server tick", "How many chunk requests the pregenerator may start per server tick (it automatically uses fewer when the server is busy).", 1, 8, 1, "",
                        (c, v) -> c.farGenerationPerTick = v, c -> Math.max(1, Math.min(8, c.farGenerationPerTick))))
                .build();

        var seam = new OptionGroup.Builder()
                .add(tick("Smooth fade vanilla to LOD", "Dissolves the vanilla terrain into the LOD terrain over the last chunks of the render distance (LOD is drawn under it there) instead of a hard seam. Without a shader pack only. The LOD draws a little more near the edge.",
                        (c, v) -> c.seamFade = v, c -> c.seamFade))
                .add(slider("Fade width", "How many chunks wide the fade band is.", 1, 8, 1, " chunks",
                        (c, v) -> c.seamFadeChunks = v, c -> Math.max(1, Math.min(8, c.seamFadeChunks))))
                .build();

        var clouds = new OptionGroup.Builder()
                .add(cloudModeOption())
                .add(OptionImpl.createBuilder(Integer.class, STORAGE)
                        .setName(t("Cloud height"))
                        .setTooltip(t("Height (Y) of the cloud layer, for the Vanilla and Better Clouds modes. Far left = Default: the dimension's own height (Y 192 in the overworld). With a shader pack the pack draws its own clouds and this has no effect."))
                        .setControl(o -> new SliderControl(o, 48, 640, 16, v -> t(v <= 48 ? "Default" : "Y " + v)))
                        .setBinding((c, v) -> c.cloudHeight = v <= 48 ? 0 : v, c -> c.cloudHeight <= 0 ? 48 : Math.max(64, Math.min(640, c.cloudHeight - c.cloudHeight % 16)))
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(slider("Better Clouds opacity", "Opacity of Better Clouds (100% = the mod's default).", 20, 200, 5, "%",
                        (c, v) -> c.betterCloudsOpacityPercent = v, c -> c.betterCloudsOpacityPercent))
                .add(slider("Better Clouds brightness", "Brightness of Better Clouds (100% = the mod's default).", 20, 200, 5, "%",
                        (c, v) -> c.betterCloudsBrightnessPercent = v, c -> c.betterCloudsBrightnessPercent))
                .build();

        var seedgen = new OptionGroup.Builder()
                .add(tick("Record loaded chunks into LODs", "ON: every chunk you load is saved into the LOD database, so new terrain you fly to gets LODs. OFF: nothing new is recorded (LODs only show terrain recorded earlier), new areas will have no LODs until you turn this on again.",
                        (c, v) -> c.ingestEnabled = v, c -> c.ingestEnabled))
                .add(tick("SeedGen: fill LODs from the world seed", "Fills the LODs around you from the world seed (terrain, biomes, surface, trees, structures) without visiting the chunks. Single player and typed seeds only, entirely client side (nothing is asked of a server). Tick to start, untick to stop. Seed: single player reads it from level.dat, otherwise /voxy seedgen seed <seed>.",
                        (c, v) -> {
                            var cfg = me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get();
                            if (v) {
                                var r = me.cortex.voxy.seedgen.voxy.SeedFill.start(cfg.fillRadius, cfg.threads);
                                var mc = Minecraft.getInstance();
                                if (mc.player != null) mc.player.displayClientMessage(r, false);
                            } else {
                                me.cortex.voxy.seedgen.voxy.SeedFill.stop();
                            }
                        }, c -> me.cortex.voxy.seedgen.voxy.SeedFill.stillWorking()))
                .add(tick("SeedGen: progress indicator", "Shows a line at the top of the screen with the chunks SeedGen has done, how many are planned and chunks per second while it generates, like Distant Horizons does. Hidden when idle.",
                        (c, v) -> c.seedgenIndicator = v, c -> c.seedgenIndicator))
                .add(slider("SeedGen radius", "Radius of the seed fill around you, in chunks.", 16, 1024, 16, " chunks",
                        (c, v) -> { var cfg = me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get(); cfg.fillRadius = v; cfg.save(); },
                        c -> Math.max(16, Math.min(1024, me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().fillRadius))))
                .add(tick("SeedGen: exact decoration (real trees, plants, snow)", "ON: SeedGen runs the real world generator's surface decoration over its ground, so trees (species and shape), bushes, grass, flowers, ice and snow layers stand exactly where the real chunks have them. Slower to generate (about a real chunk's decoration time per chunk). OFF: fast statistical trees and plants that only match in density. Changing it redoes the LODs filled so far.",
                        (c, v) -> { var cfg = me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get(); cfg.exactDecoration = v; cfg.save(); },
                        c -> me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().exactDecoration))
                .add(tick("SeedGen: keep filling as you move", "Keeps the filled circle centred on you while the fill runs.",
                        (c, v) -> { var cfg = me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get(); cfg.continuous = v; cfg.save(); },
                        c -> me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().continuous))
                .build();

        var perf = new OptionGroup.Builder()
                .add(tick("Cull leaves", "Do not draw leaf faces deep inside tree canopies (vanilla chunks only). Chunks are rebuilt when this changes.",
                        (c, v) -> {
                            c.cullLeaves = v;
                            Minecraft.getInstance().execute(() -> Minecraft.getInstance().levelRenderer.allChanged());
                        }, c -> c.cullLeaves))
                .build();

        var vram = buildVramGroup();

        var diag = new OptionGroup.Builder()
                .add(tick("Open diagnostics (tick to open, or press F9)", "Shows live stats, blocks that were removed from the LOD database (removed mods) and Noviux warnings/errors. Has copy and clear buttons.",
                        (c, v) -> { if (v) OPEN_DIAG_FROM_PAGE = true; }, c -> false))
                .build();

        return new OptionPage(t("Noviux"), ImmutableList.of(lods, fog, edge, clouds, look, seedgen, perf, vram, diag));
    }

    /**
     * Video memory split between the LOD renderer and the shader pack / game (VramBudget). Both sliders in MB, the far left position is Auto
     * (sized from the detected VRAM). A change rebuilds the LOD renderer right away so the new size is used.
     */
    private static OptionGroup buildVramGroup() {
        long detected = me.cortex.voxy.client.core.VramBudget.detectedMb();
        int topRaw = (int) Math.max(4096, Math.min(65536, detected > 0 ? detected : 16384));
        final int top = topRaw - topRaw % 256;
        String usage = "";
        try {
            var vrs = RenderHolder.INSTANCE.voxy$getRenderSystem();
            if (vrs != null) {
                long[] g = vrs.geometryUsage();
                usage = " LOD geometry right now: " + (g[0] >> 20) + " MB used of " + (g[1] >> 20) + " MB.";
            }
        } catch (Throwable ignored) {}
        String info = "Detected VRAM: " + (detected > 0 ? detected + " MB (" + me.cortex.voxy.client.core.VramBudget.detectedHow() + ")" : "unknown")
                + ". Fixed LOD part (texture atlas and buffers): " + me.cortex.voxy.client.core.VramBudget.fixedLodMb() + " MB." + usage;
        int autoLod = me.cortex.voxy.client.core.VramBudget.autoLodBudgetMb();
        int autoReserve = me.cortex.voxy.client.core.VramBudget.autoShaderReserveMb();
        return new OptionGroup.Builder()
                .add(OptionImpl.createBuilder(Integer.class, STORAGE)
                        .setName(t("VRAM for LODs"))
                        .setTooltip(t("Video memory the LOD renderer may use (geometry buffer, texture atlas, LOD buffers). More lets more distant terrain stay loaded on the GPU; it never changes how LODs look. Far left = Auto ("
                                + autoLod + " MB: a quarter of the VRAM, at least the old fixed size). The LOD renderer is rebuilt when this changes. " + info))
                        .setControl(o -> new SliderControl(o, 0, top, 256, v -> t(v == 0 ? "Auto (" + autoLod + " MB)" : v + " MB")))
                        .setBinding((c, v) -> { c.vramLodBudgetMb = v; RenderHolder.INSTANCE.voxy$shutdownRenderer(); }, c -> Math.max(0, Math.min(top, c.vramLodBudgetMb - c.vramLodBudgetMb % 256)))
                        .setImpact(OptionImpact.MEDIUM)
                        .build())
                .add(OptionImpl.createBuilder(Integer.class, STORAGE)
                        .setName(t("VRAM kept free for shaders & game"))
                        .setTooltip(t("Video memory that always stays free for the shader pack (its render targets and shadow maps) and the game's textures. If the LOD budget would cut into it, the LOD geometry gets less. Far left = Auto ("
                                + autoReserve + " MB: a quarter of the VRAM, at least 2 GB). The LOD renderer is rebuilt when this changes. " + info))
                        .setControl(o -> new SliderControl(o, 0, top, 256, v -> t(v == 0 ? "Auto (" + autoReserve + " MB)" : v + " MB")))
                        .setBinding((c, v) -> { c.vramShaderReserveMb = v; RenderHolder.INSTANCE.voxy$shutdownRenderer(); }, c -> Math.max(0, Math.min(top, c.vramShaderReserveMb - c.vramShaderReserveMb % 256)))
                        .setImpact(OptionImpact.MEDIUM)
                        .build())
                .build();
    }

    /** Called on the mod event bus (client). */
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(OPEN_KEY);
        event.register(SNAPSHOT_KEY);
        event.register(DIAG_KEY);
    }

    /** Noviux cloud mode (Vanilla / Better Clouds / Off); the cloud status of the game follows it (Off = no clouds at all) */
    private static OptionImpl<VoxyConfig, CloudMode> cloudModeOption() {
        return OptionImpl.createBuilder(CloudMode.class, STORAGE)
                .setName(t("Clouds"))
                .setTooltip(t("Vanilla: the normal clouds, reaching out to the LOD distance and sorted against LODs (Fast/Fancy of the game's graphics setting). Better Clouds: the Better Clouds look (soft, shaded clouds), without a shader pack only (with a pack the pack draws its clouds). Off: no clouds."))
                .setControl(o -> new CyclingControl<>(o, CloudMode.class, new Component[]{t("Vanilla"), t("Better Clouds"), t("Off")}))
                .setBinding((c, v) -> {
                    c.cloudMode = v.ordinal();
                    applyCloudStatus(v);
                    me.cortex.voxy.forge.bc.BetterClouds.invalidate();
                }, c -> CloudMode.values()[Math.max(0, Math.min(CloudMode.values().length - 1, c.cloudMode))])
                .setImpact(OptionImpact.LOW)
                .build();
    }

    private static void applyCloudStatus(CloudMode mode) {
        var opt = Minecraft.getInstance().options.cloudStatus();
        if (mode == CloudMode.OFF) {
            opt.set(net.minecraft.client.CloudStatus.OFF);
        } else if (opt.get() == net.minecraft.client.CloudStatus.OFF) {
            opt.set(net.minecraft.client.CloudStatus.FANCY);
        }
    }

    /** replaces Embeddium's own clouds option (any option whose name is options.renderClouds) with the Noviux cloud mode option */
    private static void replaceEmbeddiumCloudsOption(java.util.List<OptionPage> pages) {
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.get(i);
            boolean pageChanged = false;
            var groups = new java.util.ArrayList<OptionGroup>();
            for (var group : page.getGroups()) {
                boolean groupChanged = false;
                var builder = new OptionGroup.Builder();
                for (var opt : group.getOptions()) {
                    if (opt.getName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc && "options.renderClouds".equals(tc.getKey())) {
                        builder.add(cloudModeOption());
                        groupChanged = true;
                    } else {
                        builder.add(opt);
                    }
                }
                groups.add(groupChanged ? builder.build() : group);
                pageChanged |= groupChanged;
            }
            if (pageChanged) {
                pages.set(i, new OptionPage(page.getId(), page.getName(), ImmutableList.copyOf(groups)));
            }
        }
    }

    public static void registerPage() {
        //the game's cloud status is the truth at startup (a user who had clouds off keeps them off)
        var status = Minecraft.getInstance().options.cloudStatus().get();
        if (status == net.minecraft.client.CloudStatus.OFF) VoxyConfig.CONFIG.cloudMode = CloudMode.OFF.ordinal();
        else if (VoxyConfig.CONFIG.cloudMode == CloudMode.OFF.ordinal()) VoxyConfig.CONFIG.cloudMode = CloudMode.VANILLA.ordinal();
        OptionGUIConstructionEvent.BUS.addListener(event -> {
            replaceEmbeddiumCloudsOption(event.getPages());
            event.addPage(buildPage());
        });
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        while (OPEN_KEY.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new SodiumOptionsGUI(null));
        }
        while (DIAG_KEY.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new NoviuxDiagnosticsScreen(null));
        }
        if (OPEN_DIAG_FROM_PAGE) {
            OPEN_DIAG_FROM_PAGE = false;
            mc.setScreen(new NoviuxDiagnosticsScreen(mc.screen));
        }
        while (SNAPSHOT_KEY.consumeClick()) {
            //F8 while looking at a rendering bug: writes the debug dump (band.txt, LOD buffers) and a frame capture to bench/debug
            try {
                new java.io.File(VoxyDebug.DIR, "band.flag").createNewFile();
                new java.io.File(VoxyDebug.DIR, "shot.flag").createNewFile();
                if (mc.player != null) mc.player.displayClientMessage(Component.literal("Noviux: snapshot saved to bench/debug (band.txt, game-shot.png)"), false);
            } catch (Throwable ignored) {}
        }
    }
}
