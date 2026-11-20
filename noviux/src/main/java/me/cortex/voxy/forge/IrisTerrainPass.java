package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.compat.DhUniformBridge;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.IGetIrisVoxyPipelineData;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import me.cortex.voxy.common.Logger;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The one place the LOD is drawn, inside Embeddium's CUTOUT terrain pass (or ForgeStageFallback AFTER_CUTOUT_BLOCKS if Embeddium
 * is absent/replaced), on whatever framebuffer is bound there: the game's main framebuffer without a shader pack, or Iris's terrain framebuffer with one.
 */
public final class IrisTerrainPass {
    private IrisTerrainPass() {}

    private static Viewport<?> frameViewport;
    private static Vec3 frameCam;
    /** beginLevelRendering prepared a viewport for this frame (pack with Voxy patch or DhUniformBridge) */
    private static boolean prepared;
    /** the LOD was drawn this frame */
    private static boolean drawn;
    private static boolean firstDrawLogged;
    public static long pipelineRuns;

    /** the current shader pack pipeline carries a Voxy patch and the LOD renderer is (or will be) the Iris pipeline */
    public static boolean handlesCurrentPipeline() {
        if (!IrisUtil.IRIS_INSTALLED || !IrisUtil.SHADER_SUPPORT) return false;
        if (IrisShaderPatch.DISABLED_AFTER_FAILURE) return false;
        var vrs = RenderHolder.INSTANCE.voxy$getRenderSystem();
        //a renderer of another kind (no pack before, or the Iris pipeline could not be created)
        if (vrs != null && !vrs.isIrisPipeline()) return false;
        Object pipeline = IrisUtil.currentIrisPipeline();
        return pipeline instanceof IGetIrisVoxyPipelineData data && data.voxy$getPipelineData() != null;
    }

    public static boolean drawnThisFrame() {
        return drawn;
    }

    private static boolean fbFallbackLogged;
    private static int fbStageLogs;
    private static void fbStage(String stage) {
        if (fbStageLogs < 12) {
            int fb = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
            fbStageLogs++;
            Logger.warn("voxy: fb stage " + stage + " drawFb=" + fb);
        }
    }

    /** HEAD of IrisRenderingPipeline.beginLevelRendering */
    public static void onBeginLevelRendering() {
        frameViewport = null;
        frameCam = null;
        prepared = false;
        drawn = false;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !VoxyConfig.CONFIG.isRenderingEnabled()) return;
        if (!IrisUtil.irisShaderPackEnabled()) return;
        boolean usePatch = handlesCurrentPipeline();
        boolean useDh = !usePatch && DhUniformBridge.isActive();
        if (!usePatch && !useDh) return;
        GlStateGuard guard = null;
        try {
            guard = GlStateGuard.captureLight();
            var vrs = ClientHooks.ensureRenderer(true);
            if (vrs == null || (usePatch && !vrs.isIrisPipeline())) return;
            var camera = mc.gameRenderer.getMainCamera();
            //camera inside water/lava/powder snow, or LOD switched off by the debug flag: the pack must not read an older frame's LOD depth
            if (camera.getFluidInCamera() != FogType.NONE || ClientHooks.NO_LOD) {
                vrs.clearIrisTargetsForSkippedFrame();
                DhUniformBridge.publishDepthTex(0);
                return;
            }
            var captured = net.irisshaders.iris.uniforms.CapturedRenderingState.INSTANCE;
            var mv = new Matrix4f(captured.getGbufferModelView());
            var proj = new Matrix4f(captured.getGbufferProjection());
            var cam = camera.getPosition();
            var target = mc.getMainRenderTarget();
            frameViewport = vrs.setupViewport(proj, mv, ClientHooks.currentFog(true), target.width, target.height, cam.x, cam.y, cam.z);
            frameCam = cam;
            prepared = frameViewport != null;
        } catch (Throwable t) {
            frameViewport = null;
            prepared = false;
            DhUniformBridge.publishDepthTex(0);
            ClientHooks.onRenderFailure(t);
        } finally {
            if (guard != null) {
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
            }
        }
    }

    /** Embeddium's CUTOUT terrain pass, before it ends (the bound framebuffer is the terrain framebuffer: the game's or Iris's) */
    public static void onCutoutPass(ChunkRenderMatrices matrices) {
        renderLodPass(new Matrix4f(matrices.projection()), new Matrix4f(matrices.modelView()));
    }

    /** Fallback hook invoked by ForgeStageFallback when Embeddium's DefaultChunkRenderer did not run this frame. */
    public static void onFallbackCutoutPass(Matrix4f projection, Matrix4f modelView) {
        renderLodPass(projection, modelView);
    }

    private static void renderLodPass(Matrix4f projection, Matrix4f modelView) {
        if (IrisUtil.irisShadowActive()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !VoxyConfig.CONFIG.isRenderingEnabled()) return;
        boolean pack = IrisUtil.irisShaderPackEnabled();
        boolean patch = pack && handlesCurrentPipeline();
        boolean useDh = !patch && pack && DhUniformBridge.isActive();
        if (patch && (!prepared || drawn)) return;
        if (drawn) return;
        drawn = true;
        pipelineRuns++;
        if (!firstDrawLogged) {
            firstDrawLogged = true;
            String mode = patch ? "shader pack with a Voxy patch" : (useDh ? "shader pack via DhUniformBridge" : (pack ? "shader pack without a Voxy patch" : "no shader pack"));
            Logger.info("voxy: drawing the LOD (" + mode + ")");
        }
        GlErrorTrace.installIfRequested();
        GlErrorTrace.tick();
        GlStateGuard guard = null;
        GpuProfile.begin();
        try {
            long t0 = GpuProfile.ENABLED ? System.nanoTime() : 0;
            guard = GlStateGuard.captureForLod(pack);
            if (GpuProfile.ENABLED) me.cortex.voxy.client.core.AbstractRenderPipeline.STAGE_NANOS.merge("cpu.guardCapture", System.nanoTime() - t0, Long::sum);
            var vrs = ClientHooks.ensureRenderer(pack);
            fbStage("ensureRenderer");
            if (vrs == null) return;
            var camera = mc.gameRenderer.getMainCamera();
            if (camera.getFluidInCamera() != FogType.NONE || ClientHooks.NO_LOD) {
                //camera inside water/lava/powder snow: do not draw LODs over the vanilla underwater view
                vrs.clearIrisTargetsForSkippedFrame();
                DhUniformBridge.publishDepthTex(0);
                return;
            }
            boolean usePreparedViewport = (patch || useDh) && prepared && frameViewport != null && frameCam != null;
            var cam = usePreparedViewport ? frameCam : camera.getPosition();
            ClientHooks.fillMasks(vrs, cam, mc);
            fbStage("fillMasks");
            Viewport<?> viewport;
            if (usePreparedViewport) {
                viewport = frameViewport;
            } else {
                var target = mc.getMainRenderTarget();
                viewport = vrs.setupViewport(projection, modelView, ClientHooks.currentFog(pack), target.width, target.height, cam.x, cam.y, cam.z);
            }
            fbStage("setupViewport");
            if (viewport == null) return;
            if (org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == 0) {
                //the terrain pass ran with the default framebuffer bound (no pack): the LOD belongs into the main render target the terrain is in
                var main = mc.getMainRenderTarget();
                if (!fbFallbackLogged) {
                    Logger.warn("voxy: fb diag read=" + org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER_BINDING) + " mainFb=" + main.frameBufferId + " size=" + main.width + "x" + main.height + " viewport=" + java.util.Arrays.toString(new int[]{org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL11C.GL_VIEWPORT)}) + " guardDraw=" + (guard == null ? -1 : guard.drawFramebuffer()));
                    fbFallbackLogged = true;
                    Logger.warn("voxy: terrain pass has the default framebuffer bound (pack=" + pack + "), drawing the LOD into the main render target " + main.frameBufferId);
                }
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            }
            vrs.renderOpaque(viewport);
            ClientHooks.afterDraw(vrs, cam, mc);
        } catch (Throwable t) {
            ClientHooks.onRenderFailure(t);
        } finally {
            if (guard != null) {
                long t1 = GpuProfile.ENABLED ? System.nanoTime() : 0;
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
                if (GpuProfile.ENABLED) me.cortex.voxy.client.core.AbstractRenderPipeline.STAGE_NANOS.merge("cpu.guardRestore", System.nanoTime() - t1, Long::sum);
            }
            GpuProfile.end();
        }
    }

    /** new frame (Forge render tick start): reset per-frame guard when beginLevelRendering did not already reset it */
    public static void newFrame() {
        if (!(IrisUtil.irisShaderPackEnabled() && (handlesCurrentPipeline() || DhUniformBridge.isActive()))) {
            drawn = false;
        }
    }
}
