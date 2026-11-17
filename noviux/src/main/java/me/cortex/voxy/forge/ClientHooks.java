package me.cortex.voxy.forge;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import me.cortex.voxy.client.ClientSessionEvents;
import me.cortex.voxy.client.VoxyClient;
import me.cortex.voxy.client.compat.FogParameters;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.service.VoxelIngestService;
import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

/** Forge replacements for the Fabric/Sodium mixins that drive Voxy. */
public final class ClientHooks {
    public static volatile boolean NO_MASK, NO_LOD, NO_WATER;
    private static boolean LAST_PACK;
    private static boolean packLogged;
    private ClientHooks() {}

    /** debug facilities (flag files polled every frame, frequent stats logging) are OFF unless -Dnoviux.debugflags=true or the autotest is running */
    private static final boolean DEBUG = Autotest.ENABLED || Boolean.getBoolean("noviux.debugflags");
    /** frames between the periodic timing log lines */
    private static final int LOG_EVERY = DEBUG ? 90 : 1800;

    /** chunk pos to the section Y indices that are not only air (what the vanilla renderer draws) */
    private static final Long2ObjectOpenHashMap<int[]> LOADED = new Long2ObjectOpenHashMap<>();
    private record Pending(LevelChunk chunk, int tries) {}
    private static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    /** false: never cut LOD out around the player, voxy only draws where vanilla depth is empty and hi-z culls the rest (no holes while flying) */
    private static final boolean EXCLUDE_VANILLA_SECTIONS = true;
    /** a chunk only masks LOD after this many ticks so embeddium has had time to build and draw it (no holes while flying), the age based mask also hides LOD that would show through vanilla leaf cut-outs */
    private static final long MASK_AFTER_TICKS = 100;
    private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap LOAD_TIME = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    /** set by the client resource reload listener (see VoxyForge), handled in the render hook */
    public static volatile boolean RELOAD_PENDING = false;

    private static long lastStats;
    private static long frames;
    private static int errLogs;

    /** VanillaCull: the chunk column is loaded and old enough that Embeddium has built it (same rule as the section mask) */
    static boolean columnReady(long chunkPos, long nowTick) {
        if (!LOADED.containsKey(chunkPos)) return false;
        return nowTick - LOAD_TIME.get(chunkPos) >= MASK_AFTER_TICKS;
    }

    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                VoxyClient.initVoxyClient();
            } catch (Throwable t) {
                Logger.error("Voxy client init failed", t);
            }
        });
    }

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        try {
            if (!ClientSessionEvents.inSession) ClientSessionEvents.sessionStart();
        } catch (Throwable t) {
            Logger.error("Voxy session start failed", t);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        try {
            me.cortex.voxy.seedgen.voxy.WorldClosing.closing();
            RenderHolder.INSTANCE.voxy$shutdownRenderer();
            RenderHolder.INSTANCE.voxy$setWorld(null);
            LOADED.clear();
            PENDING.clear();
            FarFeeder.reset();
            if (ClientSessionEvents.inSession) ClientSessionEvents.sessionEnd();
        } catch (Throwable t) {
            Logger.error("Voxy session end failed", t);
        } finally {
            me.cortex.voxy.seedgen.voxy.WorldClosing.closed();
        }
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel().isClientSide() && event.getLevel() instanceof net.minecraft.world.level.Level level) {
            me.cortex.voxy.seedgen.voxy.WorldClosing.opened();
            LOADED.clear();
            LOAD_TIME.clear();
            PENDING.clear();
            RenderHolder.INSTANCE.voxy$setWorld(level);
            ModCompat.reloadRules();
            Logger.info(ModCompat.summary());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!event.getLevel().isClientSide() || !(event.getChunk() instanceof LevelChunk chunk)) return;
        var sections = chunk.getSections();
        int[] ys = new int[sections.length];
        int n = 0;
        for (int i = 0; i < sections.length; i++) {
            if (sections[i] != null && !sections[i].hasOnlyAir()) ys[n++] = chunk.getMinSection() + i;
        }
        LOADED.put(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z), java.util.Arrays.copyOf(ys, n));
        var lvl = Minecraft.getInstance().level;
        LOAD_TIME.put(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z), lvl == null ? 0 : lvl.getGameTime());
        //client side only: every chunk the client receives is ingested (no server involvement at all, also in single player)
        if (VoxyConfig.CONFIG.ingestEnabled) {
            PENDING.add(new Pending(chunk, 0));
        } else if (!INGEST_OFF_WARNED && ++INGEST_OFF_CHUNKS > 150) {
            //recording is off and the player keeps loading new terrain: tell them once (action bar, not chat)
            INGEST_OFF_WARNED = true;
            Minecraft.getInstance().execute(() -> {
                var mc = Minecraft.getInstance();
                if (mc.gui != null) mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.literal(
                        "Noviux: recording of new terrain is OFF, new areas get no LODs (Video settings > Noviux > Record loaded chunks)"), false);
            });
        }
    }

    private static boolean INGEST_OFF_WARNED = false;
    private static int INGEST_OFF_CHUNKS = 0;

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!event.getLevel().isClientSide() || !(event.getChunk() instanceof LevelChunk chunk)) return;
        LOADED.remove(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z));
        LOAD_TIME.remove(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z));
        if (VoxyConfig.CONFIG.ingestEnabled && VoxyCommon.getInstance() != null) {
            try {
                VoxelIngestService.tryAutoIngestChunk(chunk);
            } catch (Throwable t) {
                Logger.error("Ingest on unload failed", t);
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        if (VoxyCommon.getInstance() == null) {
            PENDING.clear();
            return;
        }
        //light data arrives a bit after the chunk, retry for a short while
        int budget = 8;
        int size = PENDING.size();
        for (int i = 0; i < size && budget > 0; i++) {
            var p = PENDING.poll();
            if (p == null) break;
            //chunk was unloaded again (it is ingested on unload): drop it for free instead of retrying it 200 times behind a growing backlog
            if (!LOADED.containsKey(ChunkPos.asLong(p.chunk().getPos().x, p.chunk().getPos().z))) continue;
            boolean ok;
            try {
                ok = VoxelIngestService.tryAutoIngestChunk(p.chunk());
            } catch (Throwable t) {
                Logger.error("Ingest failed", t);
                ok = true;
            }
            budget--;
            if (!ok && p.tries() < 200) PENDING.add(new Pending(p.chunk(), p.tries() + 1));
        }
    }

    /** Like the Fabric FogRenderer mixin: remove the vanilla terrain fog so it does not hide the LODs (unless fog is right at the camera, e.g. underwater). */
    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        if (!VoxyConfig.CONFIG.isRenderingEnabled()) return;
        if (RenderHolder.INSTANCE.voxy$getRenderSystem() == null) return;
        if (event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
        //only the plain air render-distance fog, keep water, lava, powder snow, blindness and the nether style close fog
        if (event.getType() != net.minecraft.world.level.material.FogType.NONE) return;
        float rdBlocks = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16f;
        if (event.getFarPlaneDistance() < rdBlocks * 0.9f) {
            //the Nether style close fog (dimension effects say "foggy") hides every LOD: push it out like the overworld fog, but keep blindness/darkness fog
            var mc = Minecraft.getInstance();
            var cam = event.getCamera();
            boolean foggyDim = mc.level != null && mc.level.effects().isFoggyAt((int) cam.getPosition().x, (int) cam.getPosition().z);
            boolean impaired = mc.player != null && (mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS));
            if (!foggyDim || impaired) return;
        }
        event.setNearPlaneDistance(99999999f);
        event.setFarPlaneDistance(99999999f);
        event.setCanceled(true);
    }

    /** debug: capture the finished frame (after shader pack compositing, before the gui) when bench/debug/shot.flag exists */
    @SubscribeEvent
    public static void onFrameEnd(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            NoviuxClouds.nextFrame();
            FrameGpu.begin();
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;
        FrameGpu.end();
        if (!DEBUG) {
            NO_LOD = Autotest.forceNoLod;
            return;
        }
        //debug: bench/debug/tp.flag containing "x y z" teleports the player (test world only) so view dependent bugs can be reproduced
        var tf = new java.io.File(VoxyDebug.DIR, "tp.flag");
        if (tf.exists()) {
            try {
                String txt = java.nio.file.Files.readString(tf.toPath()).trim();
                tf.delete();
                var mcl = Minecraft.getInstance();
                if (mcl.player != null && !txt.isEmpty()) {
                    mcl.player.connection.sendCommand("tp @s " + txt);
                    Logger.info("voxy debug: tp " + txt);
                }
            } catch (Throwable t) {
                Logger.error("voxy debug tp failed", t);
            }
        }
        var cmdf = new java.io.File(VoxyDebug.DIR, "cmd.flag");
        if (cmdf.exists()) {
            try {
                String c = java.nio.file.Files.readString(cmdf.toPath()).trim();
                cmdf.delete();
                var mcc = Minecraft.getInstance();
                if (mcc.player != null && !c.isEmpty()) mcc.player.connection.sendCommand(c);
            } catch (Throwable ignored) {}
        }
        var escf = new java.io.File(VoxyDebug.DIR, "esc.flag");
        if (escf.exists()) {
            escf.delete();
            var mce = Minecraft.getInstance();
            //debug: same as pressing ESC in game
            if (mce.level != null && mce.screen == null) mce.pauseGame(false);
        }
        NO_WATER = new java.io.File(VoxyDebug.DIR, "nowater.flag").exists();
        NO_LOD = Autotest.forceNoLod || new java.io.File(VoxyDebug.DIR, "nolod.flag").exists();
        NO_MASK = new java.io.File(VoxyDebug.DIR, "nomask.flag").exists();
        //debug: bench/debug/shaders-on.flag or shaders-off.flag toggles the shader pack at runtime like the in-game button does
        for (String name : new String[]{"shaders-on", "shaders-off"}) {
            var sf = new java.io.File(VoxyDebug.DIR, name + ".flag");
            if (sf.exists()) {
                sf.delete();
                try {
                    var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null);
                    var cfg = api.getClass().getMethod("getConfig").invoke(api);
                    cfg.getClass().getMethod("setShadersEnabledAndApply", boolean.class).invoke(cfg, name.equals("shaders-on"));
                    Logger.info("voxy debug: " + name + " applied");
                } catch (Throwable t) {
                    Logger.error("voxy debug shader toggle failed", t);
                }
            }
        }
        var flag = new java.io.File(VoxyDebug.DIR, "shot.flag");
        if (!flag.exists()) return;
        flag.delete();
        try {
            var img = net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
            VoxyDebug.DIR.mkdirs();
            img.writeToFile(new java.io.File(VoxyDebug.DIR, "game-shot.png"));
            img.close();
            Logger.info("voxy debug: wrote game-shot.png");
        } catch (Throwable t) {
            Logger.error("voxy debug screenshot failed", t);
        }
    }

    /** debug: bench/debug/band.flag writes band.txt (which sections around the camera Embeddium shows / masks) and dumps the LOD buffers and a frame capture */
    private static void bandDebug(net.minecraft.world.phys.Vec3 cam, net.minecraft.client.Minecraft mc) {
        var flag = new java.io.File(VoxyDebug.DIR, "band.flag");
        if (!flag.exists()) return;
        flag.delete();
        try {
            var sb = new StringBuilder();
            sb.append("camera ").append(cam).append(" renderDistance ").append(mc.options.getEffectiveRenderDistance()).append(System.lineSeparator());
            var vis = VisibleSections.current();
            sb.append("visible sections: ").append(vis.size()).append(" active=").append(VisibleSections.active).append(System.lineSeparator());
            long now = System.nanoTime();
            int cx = (int) Math.floor(cam.x) >> 4, cz = (int) Math.floor(cam.z) >> 4;
            int rd = mc.options.getEffectiveRenderDistance();
            //walk east from the camera, per chunk list the section Y indices 0..7 as: V=visible+masked, v=visible but delayed (translucent), .=not visible, ?=loaded no geometry
            for (int dx = 0; dx <= rd + 4; dx++) {
                sb.append(String.format("dx=%2d x=%d :", dx, cx + dx));
                for (int y = 0; y < 8; y++) {
                    long pos = SectionPos.asLong(cx + dx, y, cz);
                    char c = '.';
                    if (vis.contains(pos)) c = VisibleSections.shouldMask(pos, now) ? 'V' : 'v';
                    sb.append(' ').append(c);
                }
                sb.append("   loaded=").append(LOADED.containsKey(ChunkPos.asLong(cx + dx, cz))).append(System.lineSeparator());
            }
            VoxyDebug.DIR.mkdirs();
            java.nio.file.Files.writeString(new java.io.File(VoxyDebug.DIR, "band.txt").toPath(), sb.toString());
            VoxyDebug.dump = true;
            new java.io.File(VoxyDebug.DIR, "shot.flag").createNewFile();
            Logger.info("voxy debug: wrote band.txt");
        } catch (Throwable t) {
            Logger.error("voxy band debug failed", t);
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        boolean shadowNow = me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive();
        FrameGpu.stamp(event.getStage().toString() + (shadowNow ? ":shadow" : ""));
        //the shadow pass of a shader pack dispatches these stage events too (sun camera matrices, shadow framebuffer): never act on them
        if (shadowNow) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && ++levelFrames % LOG_EVERY == 0) {
            Logger.info("voxy pipeline runs per frame = " + String.format("%.2f", pipelineRuns / (double) levelFrames) + " (runs=" + pipelineRuns + " frames=" + levelFrames + "), CPU ms per frame in the LOD hook (capture + pipeline + restore) over the last 90 frames = " + String.format("%.2f", runNanosWindow / (double) LOG_EVERY / 1.0e6));
            runNanosWindow = 0;
            var split = new StringBuilder("voxy hook splits (ms per frame, 90 frame average):");
            String slowest = null; long slowestNanos = 0;
            for (var e : me.cortex.voxy.client.core.AbstractRenderPipeline.STAGE_NANOS.entrySet()) {
                split.append(' ').append(e.getKey()).append('=').append(String.format("%.2f", e.getValue() / (double) LOG_EVERY / 1.0e6));
                if (!e.getKey().contains("(all)") && e.getValue() > slowestNanos) { slowestNanos = e.getValue(); slowest = e.getKey(); }
            }
            Logger.info(GpuProfile.summaryAndReset());
            Logger.info(FrameGpu.summaryAndReset() + " | " + FrameGpu.vram() + " | mc fps " + Minecraft.getInstance().getFps());
            ModCompat.summaryIfChanged();
            Logger.info(split + " | slowest part: " + slowest + " | visible sections=" + VisibleSections.current().size() + " translucent=" + VisibleSections.currentTranslucent().size() + " firstSeen=" + VisibleSections.firstSeenSize());
            me.cortex.voxy.client.core.AbstractRenderPipeline.STAGE_NANOS.clear();
        }
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled() && VoxyConfig.CONFIG.shaderLodExperimental && !VoxyConfig.CONFIG.useShaderGbuffer() && !irisPipelineActive() && !IrisTerrainPass.handlesCurrentPipeline()) {
            //plain composite mode: the pack's final passes run after this event, so remember the view and draw the LOD at the start of the GUI pass
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
                //the real view (rotation + bobbing) and projection of this frame: AFTER_LEVEL is dispatched with a different pose stack (projection + bobbing), so take them here
                DEFERRED_MV = new Matrix4f(event.getPoseStack().last().pose());
                DEFERRED_PROJ = new Matrix4f(event.getProjectionMatrix());
            }
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                DEFERRED_CAMERA = event.getCamera();
                if (DEFERRED_MV == null || DEFERRED_PROJ == null) {
                    DEFERRED_MV = new Matrix4f().rotateX((float) Math.toRadians(event.getCamera().getXRot())).rotateY((float) Math.toRadians(event.getCamera().getYRot() + 180.0f));
                    DEFERRED_PROJ = new Matrix4f(event.getProjectionMatrix());
                }
                //the pack's world depth is still intact here, keep a copy for the LOD draw that happens after the pack has finished
                GlStateGuard captureGuard = null;
                try {
                    //the blit rebinds framebuffers: without restoring them the pack's final passes drew into the wrong target (black frame in the composite mode)
                    captureGuard = GlStateGuard.capture();
                    DEFERRED_DEPTH = PackDepthCapture.capture(me.cortex.voxy.client.core.util.IrisUtil.packDepthTexture());
                } catch (Throwable t) {
                    DEFERRED_DEPTH = 0;
                    Logger.error("pack depth capture failed", t);
                } finally {
                    if (captureGuard != null) {
                        try { captureGuard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
                    }
                }
            }
            return;
        }
        run(event.getStage(), event.getCamera(), new Matrix4f(event.getPoseStack().last().pose()), new Matrix4f(event.getProjectionMatrix()));
    }

    private static boolean irisPipelineActive() {
        var vrs = RenderHolder.INSTANCE.voxy$getRenderSystem();
        return vrs != null && vrs.isIrisPipeline();
    }

    private static net.minecraft.client.Camera DEFERRED_CAMERA;
    private static Matrix4f DEFERRED_MV, DEFERRED_PROJ;
    private static int DEFERRED_DEPTH;

    @SubscribeEvent
    public static void onGuiPre(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        if (DEFERRED_CAMERA == null) return;
        var cam = DEFERRED_CAMERA;
        DEFERRED_CAMERA = null;
        run(RenderLevelStageEvent.Stage.AFTER_LEVEL, cam, DEFERRED_MV, DEFERRED_PROJ);
        DEFERRED_MV = null;
        DEFERRED_PROJ = null;
    }

    private static long levelFrames, pipelineRuns;

    static int cFbo, cDepth, cColour, cW, cH, cAge;
    private static boolean cValid;
    private static long runNanosWindow;

    private static void addSplit(String name, long nanos) {
        me.cortex.voxy.client.core.AbstractRenderPipeline.STAGE_NANOS.merge(name, nanos, Long::sum);
    }

    private static void run(RenderLevelStageEvent.Stage stage, net.minecraft.client.Camera camera, Matrix4f mvIn, Matrix4f projIn) {
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive()) return;
        //this method is called for EVERY level render stage event (about ten per frame): only the one stage that draws the LOD may pay for the (large) GL state capture
        boolean packNow = me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled();
        //the shader terrain pass draws the LOD itself: only pay for the GL state capture here when that pass did not draw this frame
        if (packNow && IrisTerrainPass.handlesCurrentPipeline() && !IrisTerrainPass.needsForgeFallback()) return;
        boolean deferredStage = packNow && !VoxyConfig.CONFIG.useShaderGbuffer() && !irisPipelineActive();
        if (stage != (deferredStage ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS)) return;
        GlErrorTrace.installIfRequested();
        GlErrorTrace.tick();
        long t0 = System.nanoTime();
        GlStateGuard guard = null;
        GpuProfile.begin();
        try {
            guard = GlStateGuard.capture();
            long t1 = System.nanoTime();
            addSplit("hook.capture", t1 - t0);
            runInner(stage, camera, mvIn, projIn);
            addSplit("hook.inner(all)", System.nanoTime() - t1);
        } finally {
            long t2 = System.nanoTime();
            if (guard != null) {
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
            }
            addSplit("hook.restore", System.nanoTime() - t2);
            GpuProfile.end();
            runNanosWindow += System.nanoTime() - t0;
        }
    }

    private static long runInnerStart, lastCk;
    private static Object RENDERER_BUILT_FOR;
    private static long retryNotBeforeMs, lastFailureLogMs;

    /** the shader terrain pass starts its own measurement here (otherwise the first checkpoint would count the whole time since the previous frame) */
    static void resetCk() {
        lastCk = System.nanoTime();
    }

    /** finds unmeasured time inside runInner: the time since the previous checkpoint is added under "ck.<name>" */
    private static void ck(String name) {
        long n = System.nanoTime();
        addSplit("ck." + name, n - lastCk);
        lastCk = n;
    }

    private static long runInnerStart2;

    private static void runInner(RenderLevelStageEvent.Stage stage, net.minecraft.client.Camera camera, Matrix4f mvIn, Matrix4f projIn) {
        runInnerStart = System.nanoTime();
        lastCk = runInnerStart;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !VoxyConfig.CONFIG.isRenderingEnabled()) return;
        //shader pack active: the pack renders the world through its own passes, so the LOD is composited onto the finished image at the end of the level render
        boolean pack = me.cortex.voxy.client.core.util.IrisUtil.irisShaderPackEnabled();
        if (pack && !VoxyConfig.CONFIG.shaderLodExperimental) return;
        ck("packQuery");
        //the pack carries a Voxy patch: the LOD is drawn inside the shader terrain pass (IrisTerrainPass), like upstream Voxy. This Forge hook only
        // steps in when that pass did not draw this frame (the Embeddium hook did not apply), so the LOD never just disappears.
        if (pack && IrisTerrainPass.handlesCurrentPipeline()) {
            if (stage == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) IrisTerrainPass.fallbackFromForgeHook();
            return;
        }
        boolean irisMode = irisPipelineActive();
        ck("irisMode");
        if (stage != ((pack && !VoxyConfig.CONFIG.useShaderGbuffer() && !irisMode) ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS)) return;
        pipelineRuns++;
        var holder = RenderHolder.INSTANCE;
        var vrs = ensureRenderer(pack);
        //camera inside water/lava/powder snow: do not draw LODs over the vanilla underwater view
        if (camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) {
            if (vrs != null) vrs.clearIrisTargetsForSkippedFrame();
            return;
        }
        ck("fluidInCamera");
        if (vrs == null) return;
        ck("holder");
        try {
            if (NO_LOD) {
                vrs.clearIrisTargetsForSkippedFrame();
                return;
            }
            var cam = camera.getPosition();
            long tBand = System.nanoTime();
            bandDebug(cam, mc);
            addSplit("pre.bandDebug", System.nanoTime() - tBand);
            var target = mc.getMainRenderTarget();
            var mv = new Matrix4f(mvIn);
            var proj = new Matrix4f(projIn);
            var fog = currentFog(pack);
            float fogEnd = RenderSystem.getShaderFogEnd();
            ck("fogParams");

            fillMasks(vrs, cam, mc);
            int depthTex = target.getDepthTextureId(), colourTex = target.getColorTextureId();
            int vw = target.width, vh = target.height;
            if (pack && !VoxyConfig.CONFIG.useShaderGbuffer() && !irisMode) {
                //composite mode: the main target depth is empty under a pack, use the pack depth copy made at the end of the level render
                if (DEFERRED_DEPTH != 0) {
                    depthTex = DEFERRED_DEPTH;
                    //the pack depth copy and the target must have the same size; with a render scale (upscaler) active they differ and drawing would fill only part of the screen
                    int dw = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(depthTex, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_WIDTH);
                    int dh = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(depthTex, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_HEIGHT);
                    if (dw != target.width || dh != target.height) return;
                }
            } else if (pack) {
                //draw into the shader pack's own terrain framebuffer (Photon packed G-buffer), the pack then lights the LOD like normal terrain
                ck("beforeFboQuery");
                if (!queryBoundPackTargets()) return;
                depthTex = cDepth;
                colourTex = cColour;
                vw = cW;
                vh = cH;
                me.cortex.voxy.client.core.PackRenderPipeline.PACK_FBO = cFbo;
            }
            long tVp = System.nanoTime();
            var viewport = vrs.setupViewport(proj, mv, fog, vw, vh, cam.x, cam.y, cam.z);
            addSplit("pre.setupViewport", System.nanoTime() - tVp);
            if (VoxyDebug.dump) { VoxyDebug.dump = false; VoxyDebug.dumpDepth(depthTex, "main-depth.png"); Logger.info("voxy debug: pack=" + pack + " fogEnd=" + fogEnd + " rsFogEnd=" + RenderSystem.getShaderFogEnd() + " capDepth=" + DEFERRED_DEPTH + " cam=" + cam); }
            ck("afterSetupViewport");
            long tPipe = System.nanoTime();
            addSplit("hook.beforePipeline", tPipe - runInnerStart);
            vrs.renderOpaque(viewport, depthTex, colourTex);
            addSplit("hook.pipeline(all)", System.nanoTime() - tPipe);
            afterDraw(vrs, cam, mc);
        } catch (Throwable t) {
            onRenderFailure(t);
        }
    }

    /** the bound draw framebuffer's depth + first colour attachment (the shader pack's terrain framebuffer), cached per framebuffer: every attachment query is a driver round trip */
    static boolean queryBoundPackTargets() {
        int fbo = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        ck("fboBindingQuery");
        if (fbo == 0) return false;
        long tFb = System.nanoTime();
        if (fbo != cFbo || ++cAge > 600) {
            //the attachments only change when the pack rebuilds its targets (resize, pack reload): query rarely, every query is a driver round trip that can wait for the GPU
            cValid = false;
            int D = org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER;
            int OT = org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE, ON = org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME;
            int dAtt = org.lwjgl.opengl.GL30C.GL_DEPTH_ATTACHMENT;
            if (org.lwjgl.opengl.GL30C.glGetFramebufferAttachmentParameteri(D, dAtt, OT) != org.lwjgl.opengl.GL11C.GL_TEXTURE) dAtt = org.lwjgl.opengl.GL30C.GL_DEPTH_STENCIL_ATTACHMENT;
            if (org.lwjgl.opengl.GL30C.glGetFramebufferAttachmentParameteri(D, dAtt, OT) == org.lwjgl.opengl.GL11C.GL_TEXTURE) {
                int packDepth = org.lwjgl.opengl.GL30C.glGetFramebufferAttachmentParameteri(D, dAtt, ON);
                int packColour = 0;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 8; i++) {
                    int att = org.lwjgl.opengl.GL30C.GL_COLOR_ATTACHMENT0 + i;
                    if (org.lwjgl.opengl.GL30C.glGetFramebufferAttachmentParameteri(D, att, OT) == org.lwjgl.opengl.GL11C.GL_TEXTURE) {
                        int name = org.lwjgl.opengl.GL30C.glGetFramebufferAttachmentParameteri(D, att, ON);
                        if (packColour == 0) packColour = name;
                        sb.append(" att").append(i).append("=tex").append(name);
                    }
                }
                if (packColour != 0 && packDepth != 0) {
                    cDepth = packDepth;
                    cColour = packColour;
                    cW = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(packDepth, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_WIDTH);
                    cH = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(packDepth, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_HEIGHT);
                    cFbo = fbo;
                    cAge = 0;
                    cValid = true;
                    Logger.info("voxy pack fbo=" + fbo + " depth=" + packDepth + " size=" + cW + "x" + cH + sb);
                }
            }
        }
        addSplit("pre.fbQueries", System.nanoTime() - tFb);
        return cValid;
    }

    /**
     * Renderer lifecycle shared by the Forge stage hook and the shader terrain pass: drops the renderer when the pack state, the resources, the shader pipeline or the
     * pack's block ID map changed, and (re)creates it, with a back-off after failures. Returns null when there is no renderer this frame.
     */
    static me.cortex.voxy.client.core.VoxyRenderSystem ensureRenderer(boolean pack) {
        var holder = RenderHolder.INSTANCE;
        //a patched LOD shader failed to compile: drop the shader pack integration for this session and use the composite mode, never leave a broken picture
        if (me.cortex.voxy.client.iris.IrisShaderPatch.PATCH_FAILED) {
            me.cortex.voxy.client.iris.IrisShaderPatch.PATCH_FAILED = false;
            me.cortex.voxy.client.iris.IrisShaderPatch.DISABLED_AFTER_FAILURE = true;
            holder.voxy$shutdownRenderer();
            Logger.error("voxy: the shader pack LOD patch failed to compile, falling back to the composite mode");
            return null;
        }
        //the render pipeline differs with and without a shader pack: rebuild the renderer when that changes
        if (pack != LAST_PACK) {
            LAST_PACK = pack;
            if (holder.voxy$getRenderSystem() != null) holder.voxy$shutdownRenderer();
            Logger.info("voxy: shader pack " + (pack ? "active" : "off") + ", rebuilding renderer");
        }
        var vrs = holder.voxy$getRenderSystem();
        //a resource reload (texture/resource pack on or off, F3+T): the baked LOD models are from the old resources, rebuild the renderer once
        // (several reloads in a row only set the flag again). The LOD database is untouched, the models are re-baked from the new pack.
        if (RELOAD_PENDING) {
            RELOAD_PENDING = false;
            if (vrs != null) {
                Logger.info("voxy: resources reloaded, rebuilding renderer so the LOD models use the new textures");
                holder.voxy$shutdownRenderer();
                vrs = null;
            }
        }
        //the shader pack pipeline is replaced on every pack reload / option change / shader toggle, the old one (and the render targets our Iris LOD pipeline was built on) is destroyed:
        // a renderer built for an older pipeline must never draw again
        Object irisNow = pack ? me.cortex.voxy.client.core.util.IrisUtil.currentIrisPipeline() : null;
        if (vrs != null && irisNow != RENDERER_BUILT_FOR) {
            Logger.info("voxy: shader pipeline changed (pack reload / option change), rebuilding renderer");
            holder.voxy$shutdownRenderer();
            vrs = null;
        }
        //the pack's block ID map (block.properties, with block tags once the client has them) is baked into the LOD models: rebuild when Neovis replaced it
        Object idsNow = pack ? me.cortex.voxy.client.core.util.IrisUtil.currentBlockStateIds() : null;
        if (vrs != null && vrs.isIrisPipeline() && idsNow != IDS_BUILT_FOR) {
            Logger.info("voxy: the shader pack's block ID map changed (block tags arrived or were reloaded), rebuilding renderer so the LOD gets the pack's material IDs");
            holder.voxy$shutdownRenderer();
            vrs = null;
        }
        if (vrs == null) {
            if (System.currentTimeMillis() < retryNotBeforeMs) return null;//back off after a failed frame, never rebuild every frame
            if (holder.hasFailed() || VoxyCommon.getInstance() == null) return null;
            holder.voxy$createRenderer();
            vrs = holder.voxy$getRenderSystem();
            if (vrs == null) return null;
            RENDERER_BUILT_FOR = irisNow;
            IDS_BUILT_FOR = idsNow;
        }
        return vrs;
    }

    private static Object IDS_BUILT_FOR;

    /** fog for the LOD: with a pack the pack does its own fog through the Iris uniforms, so vanilla's terrain fog is pushed out (only has to be valid there) */
    static FogParameters currentFog(boolean pack) {
        float[] fc = RenderSystem.getShaderFogColor();
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        //The Fabric version mixes into FogRenderer to push vanilla env fog to infinity (unless fog is right at the camera, e.g. underwater)
        //camera inside water, lava or powder snow: vanilla's own fog (dark blue murk underwater) must stay on the LOD too, otherwise the LOD water and terrain
        // beyond the vanilla distance show bright and clear next to the murky vanilla terrain (Janne's underwater screenshot)
        boolean cameraInFluid = false;
        try {
            var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
            cameraInFluid = cam.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE;
        } catch (Throwable ignored) {}
        if (pack || (!cameraInFluid && fogEnd >= 10 && VoxyConfig.CONFIG.getFogMode().removesVanillaEnvFog)) {
            fogStart = 99999999f;
            fogEnd = 99999999f;
        }
        return new FogParameters(fc[0], fc[1], fc[2], fc[3], fogStart, fogEnd);
    }

    /** water columns + the exact LOD mask (sections Embeddium really has built and visible this frame): must run after Embeddium collected this frame's sections */
    static void fillMasks(me.cortex.voxy.client.core.VoxyRenderSystem vrs, net.minecraft.world.phys.Vec3 cam, Minecraft mc) {
        long tWater = System.nanoTime();
        if (VisibleSections.active) {
            WaterColumns.update((int) Math.floor(cam.x) >> 4, (int) Math.floor(cam.z) >> 4, VisibleSections.currentTranslucent());
        }
        addSplit("pre.waterColumns", System.nanoTime() - tWater);
        SeamFade.update(mc, cam.x, cam.z);
        long tMask = System.nanoTime();
        //Tell voxy which sections vanilla (embeddium) really has built and visible, so LOD is hidden exactly there and nowhere else
        if (vrs.visbleSectionStream != null) {
            vrs.visbleSectionStream.reset();
            if (NO_MASK) {
                //debug: no section mask at all
            } else if (VisibleSections.active) {
                long nowNs = System.nanoTime();
                for (long pos : VisibleSections.current()) {
                    if (VisibleSections.shouldMask(pos, nowNs)) vrs.visbleSectionStream.put(pos);
                }
            } else if (EXCLUDE_VANILLA_SECTIONS) {
                int cx = (int) Math.floor(cam.x) >> 4, cz = (int) Math.floor(cam.z) >> 4;
                int rd = Math.max(1, mc.options.getEffectiveRenderDistance() - 1);
                long nowTick = mc.level.getGameTime();
                for (int x = cx - rd; x <= cx + rd; x++) {
                    for (int z = cz - rd; z <= cz + rd; z++) {
                        long ck = ChunkPos.asLong(x, z);
                        var ys = LOADED.get(ck);
                        if (ys == null) continue;
                        if (nowTick - LOAD_TIME.get(ck) < MASK_AFTER_TICKS) continue;
                        for (int y : ys) vrs.visbleSectionStream.put(SectionPos.asLong(x, y, z));
                    }
                }
            }
        }
        addSplit("pre.maskStream", System.nanoTime() - tMask);
    }

    /** frame counter, rare GL error check and the periodic stats line, after the LOD was drawn */
    static void afterDraw(me.cortex.voxy.client.core.VoxyRenderSystem vrs, net.minecraft.world.phys.Vec3 cam, Minecraft mc) {
        frames++;
        if (frames % 90 == 0) {//glGetError can be a CPU-GPU sync point, never every frame
            int glErr = org.lwjgl.opengl.GL11C.glGetError();
            if (glErr != 0 && errLogs++ < 5) Logger.info("voxy GL error after renderOpaque (ignored, not shown in chat): 0x" + Integer.toHexString(glErr));
            while (org.lwjgl.opengl.GL11C.glGetError() != 0) {}
        }
        long now = System.currentTimeMillis();
        if (now - lastStats > (DEBUG || NoviuxDiagnostics.screenOpen ? 5000 : 60000)) {
            lastStats = now;
            var target = mc.getMainRenderTarget();
            var lines = new java.util.ArrayList<String>();
            vrs.addDebugInfo(lines);
            Logger.info("voxy stats: fps=" + mc.getFps() + " frames=" + frames + " vp=" + target.width + "x" + target.height + " fogEnd=" + RenderSystem.getShaderFogEnd() + " cam=" + (int) cam.x + "," + (int) cam.y + "," + (int) cam.z + " loadedChunks=" + LOADED.size() + " pendingIngest=" + PENDING.size() + " :: " + String.join(" | ", lines));
        }
    }

    /** a frame of the LOD draw threw: log (rate limited), shut the renderer down and retry in 2 s */
    static void onRenderFailure(Throwable t) {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastFailureLogMs > 30_000) {
            lastFailureLogMs = nowMs;
            Logger.error("Voxy render failed, disabling renderer (retrying in 2 s)", t);
        }
        me.cortex.voxy.client.TimingStatistics.resetSamplers();
        RenderHolder.INSTANCE.voxy$shutdownRenderer();
        retryNotBeforeMs = nowMs + 2000;
    }

    /** debug (every LOG_EVERY frames in Iris mode): the same world point projected with vanilla's matrices, the LOD draw's matrix and the vxViewProj uniform given to the pack */
    static void logProjectionCheck(net.minecraft.client.Camera camera, Matrix4f proj, Matrix4f mv, me.cortex.voxy.client.core.rendering.Viewport<?> viewport) {
        if (viewport == null || frames % LOG_EVERY != 0) return;
        try {
            var look = camera.getLookVector();
            var pw = new org.joml.Vector4f(look.x() * 200f, look.y() * 200f + 20f, look.z() * 200f, 1f);
            var a = new Matrix4f(proj).mul(mv).transform(new org.joml.Vector4f(pw));
            var b = new Matrix4f(viewport.MVP).transform(new org.joml.Vector4f(pw));
            var c = me.cortex.voxy.client.iris.VoxyUniforms.getViewProjection().transform(new org.joml.Vector4f(pw));
            Logger.info(String.format("voxy iris proj check pitch=%.1f yaw=%.1f ndc vanilla=(%.4f,%.4f,%.5f) lodMVP=(%.4f,%.4f,%.5f) vxViewProj=(%.4f,%.4f,%.5f) lodNear=%.1f lodFar=%.0f",
                    camera.getXRot(), camera.getYRot(),
                    a.x / a.w, a.y / a.w, a.z / a.w, b.x / b.w, b.y / b.w, b.z / b.w, c.x / c.w, c.y / c.w, c.z / c.w, viewport.nearPlane, viewport.farPlane));
        } catch (Throwable ex) {
            Logger.error("voxy iris proj check failed", ex);
        }
    }
}
