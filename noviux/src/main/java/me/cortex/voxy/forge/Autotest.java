package me.cortex.voxy.forge;

import com.mojang.blaze3d.platform.NativeImage;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

/**
 * Debug-only self test, completely inactive unless the JVM property -Dnoviux.autotest=&lt;world folder name | new&gt; is set.
 * It opens the world (or creates "noviux-autotest" with a fixed seed), waits for the LOD to load, sweeps the camera (level in 4 yaw directions, 60 degrees down,
 * 45 degrees up), measures FPS / GPU time / GL errors per direction with the LOD on and once more with the LOD off (baseline), saves a screenshot of every
 * view to bench/debug/autotest and quits through Minecraft's own stop().
 * Properties: noviux.autotest.warmup (seconds after joining, default 120), noviux.autotest.settle (default 3), noviux.autotest.measure (default 5),
 * noviux.autotest.seed (default 424242), noviux.autotest.label (text added to the file names).
 */
public final class Autotest {
    private Autotest() {}

    public static final String WORLD = System.getProperty("noviux.autotest");
    public static final boolean ENABLED = WORLD != null && !WORLD.isEmpty();
    /** the LOD is switched off by the baseline pass (read by ClientHooks) */
    public static volatile boolean forceNoLod = Boolean.getBoolean("noviux.autotest.nolod");
    private static final boolean ALWAYS_NOLOD = Boolean.getBoolean("noviux.autotest.nolod");

    private static final double WARMUP = dbl("noviux.autotest.warmup", 120);
    private static final double SETTLE = dbl("noviux.autotest.settle", 3);
    private static final double MEASURE = dbl("noviux.autotest.measure", 5);
    /** -Dnoviux.autotest.rd=160,640: slider values (1/16 units, shown as chunks = v*2) tried one after the other with a screenshot each, before the sweep */
    private static final int[] RD_VALUES = ints("noviux.autotest.rd");
    /** -Dnoviux.autotest.reload=on,reload,reload,off,on : shader pack changes at runtime (on/off = shader toggle, reload = Iris.reload() like an option change), 10 s and a screenshot after each */
    private static final String[] RELOAD_STEPS = System.getProperty("noviux.autotest.reload", "").isBlank() ? new String[0] : System.getProperty("noviux.autotest.reload").split("[,;]");
    private static int reloadIdx;
    private static boolean reloadShotDone, reloadShotPending;
    private static int rdIdx;
    private static boolean rdShotPending, rdShotDone;
    private static float rdOriginal = -1;
    private static final boolean FLY = Boolean.getBoolean("noviux.autotest.fly");
    private static final long SEED = (long) dbl("noviux.autotest.seed", 424242);
    private static final String LABEL = System.getProperty("noviux.autotest.label", "");
    private static final File OUT = new File(VoxyDebug.DIR, "autotest");
    private static final String RUN = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMdd-HHmmss")) + (LABEL.isEmpty() ? "" : "-" + LABEL);

    /** name, yaw, pitch (minecraft: positive pitch looks down) */
    private static final Object[][] VIEWS = parseViews();

    /** -Dnoviux.autotest.views=name:yaw:pitch;name:yaw:pitch (default: the 4 level directions, 60 down, 45 up) */
    private static Object[][] parseViews() {
        Object[][] def = {
                {"level-n", 0f, 0f}, {"level-e", 90f, 0f}, {"level-s", 180f, 0f}, {"level-w", 270f, 0f},
                {"down60", 0f, 60f}, {"up45", 0f, -45f}
        };
        try {
            String s = System.getProperty("noviux.autotest.views", "");
            if (s.isBlank()) return def;
            var out = new ArrayList<Object[]>();
            for (String v : s.split(";")) {
                String[] p = v.split(":");
                if (p.length == 3) out.add(new Object[]{p[0], Float.parseFloat(p[1]), Float.parseFloat(p[2])});
            }
            return out.isEmpty() ? def : out.toArray(new Object[0][]);
        } catch (Throwable t) {
            return def;
        }
    }

    private enum State {MENU, LOADING, WARMUP, RD, RELOAD, SWEEP, DONE}

    private static State state = State.MENU;
    private static boolean registered;
    private static long ticks, stateStart = System.nanoTime();
    private static long joinNanos;
    private static int pass, view; // pass 0 = LOD on, 1 = LOD off baseline
    private static long phaseStart;
    private static boolean measuring, shotTaken, shotPending;
    private static long frames;
    private static double frameNanosSum, worstFrame;
    private static long glErrStart;
    private static final StringBuilder SUMMARY = new StringBuilder();
    private static long lastFrameNs;

    /** debug properties must never be able to break mod loading: bad values are ignored */
    private static double dbl(String key, double def) {
        try {
            return Double.parseDouble(System.getProperty(key, String.valueOf(def)).trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static int[] ints(String key) {
        var out = new java.util.ArrayList<Integer>();
        for (String s : System.getProperty(key, "").split("[,;]")) {
            try {
                if (!s.isBlank()) out.add(Integer.parseInt(s.trim()));
            } catch (Throwable ignored) {}
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    public static void register() {
        if (!ENABLED || registered) return;
        registered = true;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(Autotest.class);
        OUT.mkdirs();
        Logger.info("noviux autotest: enabled world=" + WORLD + " run=" + RUN + " warmup=" + WARMUP + "s settle=" + SETTLE + "s measure=" + MEASURE + "s");
    }

    private static void go(State s) {
        state = s;
        stateStart = System.nanoTime();
    }

    private static double since() {
        return (System.nanoTime() - stateStart) / 1.0e9;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ENABLED || e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        ticks++;
        try {
            switch (state) {
                case MENU -> {
                    if (mc.level == null && mc.screen instanceof TitleScreen && ticks > 60) openWorld(mc);
                    else if (mc.level != null && mc.player != null) {
                        joinNanos = System.nanoTime();
                        go(State.WARMUP);
                    }
                }
                case LOADING -> {
                    if (mc.level != null && mc.player != null) {
                        joinNanos = System.nanoTime();
                        go(State.WARMUP);
                        Logger.info("noviux autotest: joined, warming up");
                    } else if (since() > 600) fail(mc, "world did not load within 10 minutes");
                }
                case WARMUP -> {
                    if (mc.player == null || mc.level == null) {
                        if (since() > 30) fail(mc, "lost the level during warm up");
                        return;
                    }
                    mc.options.hideGui = !Boolean.getBoolean("noviux.autotest.gui");
                    if (mc.screen != null) mc.setScreen(null);
                    hold(mc, FLY ? 270f : 0f, 0f);
                    if (FLY && since() > 10) {
                        //-Dnoviux.autotest.fly=true: fly east at about 30 blocks per second so the server keeps getting new chunk requests
                        mc.player.setDeltaMovement(1.5, 0, 0);
                        if (ticks % 100 == 0) {
                            Logger.info(String.format("noviux autotest fly: t=%.0fs x=%.0f z=%.0f client chunks=%d", since(), mc.player.getX(), mc.player.getZ(), mc.level.getChunkSource().getLoadedChunksCount()));
                        }
                    }
                    if (since() > 8 && !prepared) prepare(mc);
                    if (since() > WARMUP) {
                        Logger.info("noviux autotest: warm up done, pack enabled=" + me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled());
                        if (RD_VALUES.length > 0) {
                            rdOriginal = me.cortex.voxy.client.config.VoxyConfig.CONFIG.sectionRenderDistance;
                            rdIdx = 0;
                            applyRd();
                        } else {
                            startReloadOrSweep();
                        }
                    }
                }
                case RELOAD -> {
                    hold(mc, 0f, 0f);
                    if (since() > 12 && !reloadShotDone) reloadShotPending = true;
                }
                case RD -> {
                    hold(mc, 0f, 0f);
                    if (since() > 25 && !rdShotDone) rdShotPending = true;
                }
                case SWEEP -> sweep(mc);
                case DONE -> {
                    if (since() > 3) {
                        Logger.info("noviux autotest: DONE, stopping minecraft");
                        mc.stop();
                        state = State.MENU;
                        ticks = Long.MIN_VALUE / 2; // never again
                    }
                }
            }
        } catch (Throwable t) {
            Logger.error("noviux autotest failed", t);
            fail(mc, "exception " + t);
        }
    }

    private static void startReloadOrSweep() {
        if (RELOAD_STEPS.length == 0) {
            startSweep();
            return;
        }
        reloadIdx = 0;
        applyReloadStep();
    }

    private static void applyReloadStep() {
        String step = RELOAD_STEPS[reloadIdx].trim();
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null);
            var cfg = api.getClass().getMethod("getConfig").invoke(api);
            if (step.equals("on") || step.equals("off")) {
                cfg.getClass().getMethod("setShadersEnabledAndApply", boolean.class).invoke(cfg, step.equals("on"));
            } else {
                Class.forName("net.irisshaders.iris.Iris").getMethod("reload").invoke(null);
            }
            Logger.info("noviux autotest: reload step " + (reloadIdx + 1) + "/" + RELOAD_STEPS.length + " '" + step + "' applied");
        } catch (Throwable t) {
            Logger.error("noviux autotest: reload step '" + step + "' failed", t);
        }
        reloadShotDone = false;
        reloadShotPending = false;
        go(State.RELOAD);
    }

    private static void startSweep() {
        pass = 0;
        view = 0;
        forceNoLod = false;
        beginView();
        go(State.SWEEP);
        Logger.info("noviux autotest: sweep start");
    }

    private static void applyRd() {
        int v = RD_VALUES[rdIdx];
        var cfg = me.cortex.voxy.client.config.VoxyConfig.CONFIG;
        cfg.sectionRenderDistance = v / 16f;
        var vrs = me.cortex.voxy.client.core.IVoxyRenderSystemHolder.getNullable();
        if (vrs != null) vrs.setRenderDistance(cfg.sectionRenderDistance);
        rdShotPending = false;
        rdShotDone = false;
        go(State.RD);
        Logger.info("noviux autotest: LOD render distance slider value " + v + " = " + (v * 2) + " chunks (sectionRenderDistance=" + cfg.sectionRenderDistance + ", vxRenderDistance=" + Math.round(cfg.sectionRenderDistance * 32) + ")");
    }

    private static boolean prepared;

    private static void prepare(Minecraft mc) {
        prepared = true;
        var p = mc.player;
        //commands only change the weather / time for a reproducible picture, the autotest is a debug tool
        p.connection.sendCommand("gamemode creative");
        p.connection.sendCommand("time set 6000");
        p.connection.sendCommand("gamerule doDaylightCycle false");
        p.connection.sendCommand("weather clear");
        if (WORLD.equals("new")) p.connection.sendCommand("tp @s 0 160 0");
        Logger.info("noviux autotest: prepared (creative, noon, clear)");
        probeModels();
    }

    /**
     * -Dnoviux.autotest.probe=id1,id2,...: bakes up to 8 states of each block exactly like the LOD does (compat layer included) with a private bakery and writes the six
     * baked faces as a contact sheet to autotest/probe-*.png, so how the LOD sees a modded block can be checked without finding it in a world.
     */
    private static void probeModels() {
        String list = System.getProperty("noviux.autotest.probe", "");
        if (list.isEmpty()) return;
        long buf = org.lwjgl.system.MemoryUtil.nmemAlloc(16L * 16 * 8 * 6);
        var bakery = new me.cortex.voxy.client.core.model.bakery.SoftwareModelTextureBakery();
        try {
            bakery.setupTexture();
            for (String id : list.split(",")) {
                var rl = net.minecraft.resources.ResourceLocation.tryParse(id.trim());
                var block = rl == null ? null : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(rl).orElse(null);
                if (block == null) {
                    Logger.info("noviux autotest probe: no block " + id);
                    continue;
                }
                var states = block.getStateDefinition().getPossibleStates();
                int step = Math.max(1, states.size() / 8);
                int n = 0;
                for (int i = 0; i < states.size() && n < 8; i += step, n++) {
                    var original = states.get(i);
                    var state = ModCompat.mapForBake(original);
                    if (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && n == 0) logFluid(state);
                    int flags = bakery.renderToOutput(state, buf, false);
                    int scale = 8, size = 16 * scale;
                    var img = new NativeImage(size * 6, size, false);
                    long drawn = 0;
                    for (int f = 0; f < 6; f++) {
                        for (int y = 0; y < 16; y++) {
                            for (int x = 0; x < 16; x++) {
                                int c = org.lwjgl.system.MemoryUtil.memGetInt(buf + (16L * 16 * 8) * f + (y * 16L + x) * 8);
                                if ((c >>> 24) != 0) drawn++;
                                int shown = (c >>> 24) == 0 ? 0xFF303030 : (c | 0xFF000000);
                                for (int sy = 0; sy < scale; sy++) for (int sx = 0; sx < scale; sx++) img.setPixelRGBA(f * size + x * scale + sx, y * scale + sy, shown);
                            }
                        }
                    }
                    String name = "probe-" + RUN + "-" + rl.getNamespace() + "_" + rl.getPath() + "-" + n + ".png";
                    img.writeToFile(new File(OUT, name));
                    img.close();
                    Logger.info("noviux autotest probe: " + original + " -> baked " + state.getBlock() + " coverage=" + String.format("%.1f%%", drawn * 100.0 / (16 * 16 * 6)) + " flags=" + flags + " file " + name);
                }
            }
        } catch (Throwable t) {
            Logger.error("noviux autotest probe failed", t);
        } finally {
            bakery.free();
            org.lwjgl.system.MemoryUtil.nmemFree(buf);
        }
        Logger.info(ModCompat.summary());
    }

    /** what Forge's client fluid extension says about the fluid: textures, tint with and without a level, and the average colour of the still texture */
    private static void logFluid(net.minecraft.world.level.block.state.BlockState state) {
        try {
            var fs = state.getFluidState();
            var ext = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(fs);
            var mc = Minecraft.getInstance();
            int tintNoLevel = ext.getTintColor();
            int tintLevel = ext.getTintColor(fs, mc.level, net.minecraft.core.BlockPos.ZERO);
            var still = ext.getStillTexture(fs, mc.level, net.minecraft.core.BlockPos.ZERO);
            var flowing = ext.getFlowingTexture(fs, mc.level, net.minecraft.core.BlockPos.ZERO);
            var sprite = mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(still);
            var img = sprite.contents().getOriginalImage();
            long r = 0, g = 0, b = 0, a = 0, cnt = 0;
            for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
                int c = img.getPixelRGBA(x, y);
                a += c >>> 24; b += (c >> 16) & 255; g += (c >> 8) & 255; r += c & 255; cnt++;
            }
            Logger.info(String.format("noviux autotest fluid %s: still=%s flowing=%s tint()=0x%08X tint(level)=0x%08X, still texture average rgba=%d,%d,%d,%d isSource=%s height(level)=%s",
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()), still, flowing, tintNoLevel, tintLevel, r / cnt, g / cnt, b / cnt, a / cnt,
                    fs.isSource(), fs.getOwnHeight()));
        } catch (Throwable t) {
            Logger.error("noviux autotest fluid log failed", t);
        }
    }

    private static void hold(Minecraft mc, float yaw, float pitch) {
        var p = mc.player;
        if (p == null) return;
        p.getAbilities().mayfly = true;
        p.getAbilities().flying = true;
        p.setDeltaMovement(0, 0, 0);
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yRotO = yaw;
        p.xRotO = pitch;
        p.setYHeadRot(yaw);
    }

    private static void openWorld(Minecraft mc) {
        go(State.LOADING);
        if (WORLD.equals("new")) {
            String name = "noviux-autotest";
            if (new File(mc.gameDirectory, "saves/" + name).exists()) {
                Logger.info("noviux autotest: loading existing test world " + name);
                mc.createWorldOpenFlows().loadLevel(mc.screen, name);
            } else {
                Logger.info("noviux autotest: creating world " + name + " seed " + SEED);
                var rules = new GameRules();
                var settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(SEED, true, false), WorldPresets::createNormalWorldDimensions);
            }
        } else {
            Logger.info("noviux autotest: loading world " + WORLD);
            mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
        }
    }

    private static void fail(Minecraft mc, String why) {
        Logger.info("noviux autotest: FAILED " + why);
        SUMMARY.append("FAILED ").append(why).append('\n');
        writeSummary();
        mc.stop();
        state = State.DONE;
        ticks = Long.MIN_VALUE / 2;
    }

    private static void beginView() {
        phaseStart = System.nanoTime();
        measuring = false;
        shotTaken = false;
        shotPending = false;
        frames = 0;
        frameNanosSum = 0;
        worstFrame = 0;
    }

    private static String viewName() {
        return (pass == 0 ? "lod" : "base") + "-" + VIEWS[view][0];
    }

    private static void sweep(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            fail(mc, "lost the level during the sweep");
            return;
        }
        hold(mc, (float) VIEWS[view][1], (float) VIEWS[view][2]);
        forceNoLod = pass == 1 || ALWAYS_NOLOD;
        double t = (System.nanoTime() - phaseStart) / 1.0e9;
        if (!measuring && t >= SETTLE) {
            measuring = true;
            frames = 0;
            frameNanosSum = 0;
            worstFrame = 0;
            glErrStart = GlErrorTrace.total();
            GpuProfile.summaryAndReset();
        }
        if (measuring && t >= SETTLE + MEASURE && !shotTaken) {
            shotPending = true; // the screenshot is taken at the end of the next frame, the result is logged there
        }
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent e) {
        if (!ENABLED || (state != State.SWEEP && state != State.RD && state != State.RELOAD)) return;
        long now = System.nanoTime();
        if (state == State.RELOAD) {
            if (e.phase == TickEvent.Phase.END && reloadShotPending && !reloadShotDone) {
                reloadShotDone = true;
                try {
                    var img = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
                    img.writeToFile(new File(OUT, RUN + "-reload-" + (reloadIdx + 1) + "-" + RELOAD_STEPS[reloadIdx].trim() + ".png"));
                    img.close();
                } catch (Throwable t) {
                    Logger.error("noviux autotest: reload screenshot failed", t);
                }
                Logger.info("noviux autotest RELOAD RESULT step " + (reloadIdx + 1) + " '" + RELOAD_STEPS[reloadIdx].trim() + "': pack enabled=" + me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled() + " fps=" + Minecraft.getInstance().getFps() + " " + GpuProfile.summaryAndReset());
                reloadIdx++;
                if (reloadIdx < RELOAD_STEPS.length) applyReloadStep();
                else startSweep();
            }
            return;
        }
        if (state == State.RD) {
            if (e.phase == TickEvent.Phase.END && rdShotPending && !rdShotDone) {
                rdShotDone = true;
                try {
                    var img = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
                    img.writeToFile(new File(OUT, RUN + "-rd-" + RD_VALUES[rdIdx] + ".png"));
                    img.close();
                } catch (Throwable t) {
                    Logger.error("noviux autotest: rd screenshot failed", t);
                }
                Logger.info("noviux autotest RD RESULT value=" + RD_VALUES[rdIdx] + " (" + RD_VALUES[rdIdx] * 2 + " chunks): " + GpuProfile.summaryAndReset());
                rdIdx++;
                if (rdIdx < RD_VALUES.length) {
                    applyRd();
                } else {
                    var cfg = me.cortex.voxy.client.config.VoxyConfig.CONFIG;
                    cfg.sectionRenderDistance = rdOriginal;
                    var vrs = me.cortex.voxy.client.core.IVoxyRenderSystemHolder.getNullable();
                    if (vrs != null) vrs.setRenderDistance(rdOriginal);
                    startReloadOrSweep();
                }
            }
            return;
        }
        if (e.phase == TickEvent.Phase.START) {
            //frame time = time between two frame starts (includes the GPU wait of the buffer swap)
            if (measuring && !shotPending && lastFrameNs != 0) {
                double dt = now - lastFrameNs;
                frames++;
                frameNanosSum += dt;
                worstFrame = Math.max(worstFrame, dt);
            }
            lastFrameNs = now;
            return;
        }
        if (!shotPending || shotTaken) return;
        shotTaken = true;
        try {
            var img = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
            String name = RUN + "-" + viewName() + ".png";
            img.writeToFile(new File(OUT, name));
            img.close();
        } catch (Throwable t) {
            Logger.error("noviux autotest: screenshot failed", t);
        }
        double avgMs = frames == 0 ? 0 : frameNanosSum / frames / 1.0e6;
        String line = String.format("noviux autotest RESULT %s: frames=%d fps=%.1f avgFrameMs=%.2f worstFrameMs=%.1f glErrors=%d | %s",
                viewName(), frames, avgMs == 0 ? 0 : 1000.0 / avgMs, avgMs, worstFrame / 1.0e6, GlErrorTrace.total() - glErrStart, GpuProfile.summaryAndReset());
        Logger.info(line);
        SUMMARY.append(line).append('\n');
        view++;
        if (view >= VIEWS.length) {
            view = 0;
            pass++;
        }
        if (pass >= 2) {
            forceNoLod = false;
            writeSummary();
            go(State.DONE);
        } else {
            beginView();
        }
    }

    private static void writeSummary() {
        try {
            OUT.mkdirs();
            try (var w = new PrintWriter(new File(OUT, RUN + "-summary.txt"), "UTF-8")) {
                w.print(SUMMARY);
            }
        } catch (Throwable t) {
            Logger.error("noviux autotest: summary write failed", t);
        }
    }
}
