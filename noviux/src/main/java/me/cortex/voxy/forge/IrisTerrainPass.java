package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.IGetIrisVoxyPipelineData;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Shader packs with a Voxy patch (voxy.json, e.g. Photon): the LOD is drawn the way upstream Voxy does it with Iris.
 * <ul>
 *   <li>{@link #onBeginLevelRendering}: HEAD of the Iris (Neovis/Oculus) pipeline's beginLevelRendering, once per frame after the main framebuffer clear and
 *   before the shadow pass and the pack's prepare passes. The LOD viewport is set up here from the matrices Iris captured for this frame (gbufferModelView /
 *   gbufferProjection), so the vx* uniforms every pack program reads this frame (shadow, prepare, deferred, composite) belong to this frame.</li>
 *   <li>{@link #onCutoutPass}: Embeddium's DefaultChunkRenderer.render for the CUTOUT pass, right before it ends the pass (MixinDefaultChunkRenderer), i.e. inside
 *   the shader terrain pass with Iris's terrain framebuffer bound, after all opaque and cutout terrain. Opaque and translucent LOD are drawn there into the pack's
 *   targets (voxy.json draw buffers).</li>
 *   <li>Shadow pass: nothing (the viewport is null while Iris renders shadows), like upstream.</li>
 * </ul>
 * If the Embeddium hook did not draw (it did not apply), the Forge AFTER_CUTOUT_BLOCKS hook draws the prepared frame instead, so the LOD never just vanishes.
 */
public final class IrisTerrainPass {
    private IrisTerrainPass() {}

    private static Viewport<?> frameViewport;
    private static Vec3 frameCam;
    /** beginLevelRendering prepared a viewport for this frame */
    private static boolean prepared;
    /** the LOD was drawn this frame (by the terrain pass or the Forge fallback) */
    private static boolean drawn;
    private static boolean fallbackLogged, firstDrawLogged;

    /** the current shader pack pipeline carries a Voxy patch and the LOD renderer is (or will be) the Iris pipeline: this class owns the LOD draw */
    public static boolean handlesCurrentPipeline() {
        if (!IrisUtil.IRIS_INSTALLED || !IrisUtil.SHADER_SUPPORT) return false;
        var cfg = VoxyConfig.CONFIG;
        if (!cfg.shaderLodExperimental || !cfg.useShaderIris() || IrisShaderPatch.DISABLED_AFTER_FAILURE) return false;
        var vrs = RenderHolder.INSTANCE.voxy$getRenderSystem();
        //a renderer of another kind (no pack before, or the Iris pipeline could not be created): the Forge path rebuilds or keeps it
        if (vrs != null && !vrs.isIrisPipeline()) return false;
        Object pipeline = IrisUtil.currentIrisPipeline();
        return pipeline instanceof IGetIrisVoxyPipelineData data && data.voxy$getPipelineData() != null;
    }

    /** HEAD of IrisRenderingPipeline.beginLevelRendering */
    public static void onBeginLevelRendering() {
        frameViewport = null;
        frameCam = null;
        prepared = false;
        drawn = false;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !VoxyConfig.CONFIG.isRenderingEnabled()) return;
        if (!IrisUtil.irisShaderPackEnabled() || !handlesCurrentPipeline()) return;
        GlStateGuard guard = null;
        try {
            guard = GlStateGuard.capture();
            var vrs = ClientHooks.ensureRenderer(true);
            if (vrs == null || !vrs.isIrisPipeline()) return;
            var camera = mc.gameRenderer.getMainCamera();
            //camera inside water/lava/powder snow, or LOD switched off by the debug flag: the pack must not read an older frame's LOD depth
            if (camera.getFluidInCamera() != FogType.NONE || ClientHooks.NO_LOD) {
                vrs.clearIrisTargetsForSkippedFrame();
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
            ClientHooks.logProjectionCheck(camera, proj, mv, frameViewport);
        } catch (Throwable t) {
            frameViewport = null;
            prepared = false;
            ClientHooks.onRenderFailure(t);
        } finally {
            if (guard != null) {
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
            }
        }
    }

    /** Embeddium's CUTOUT terrain pass, before it ends (Iris's terrain framebuffer and program are bound) */
    public static void onCutoutPass() {
        if (!prepared || drawn) return;
        if (IrisUtil.irisShadowActive()) return;
        if (!firstDrawLogged) {
            firstDrawLogged = true;
            Logger.info("voxy: drawing the LOD inside the shader terrain pass (Embeddium CUTOUT pass, Iris terrain framebuffer)");
        }
        draw(true);
    }

    /** the frame was prepared but the terrain pass did not draw it (yet) */
    static boolean needsForgeFallback() {
        return prepared && !drawn;
    }

    /** Forge AFTER_CUTOUT_BLOCKS (the caller already saved the GL state): draw the prepared frame if the terrain pass hook did not */
    static void fallbackFromForgeHook() {
        if (!needsForgeFallback()) return;
        if (!fallbackLogged) {
            fallbackLogged = true;
            Logger.warn("voxy: the Embeddium terrain pass hook did not draw this frame, drawing the LOD from the Forge AFTER_CUTOUT_BLOCKS hook instead");
        }
        draw(false);
    }

    private static void draw(boolean ownGuard) {
        drawn = true;
        var vrs = RenderHolder.INSTANCE.voxy$getRenderSystem();
        if (vrs == null || !vrs.isIrisPipeline() || frameViewport == null) return;
        var mc = Minecraft.getInstance();
        GlErrorTrace.installIfRequested();
        GlErrorTrace.tick();
        GlStateGuard guard = null;
        if (ownGuard) GpuProfile.begin();
        try {
            if (ownGuard) guard = GlStateGuard.capture();
            ClientHooks.resetCk();
            ClientHooks.fillMasks(vrs, frameCam, mc);
            //the bound framebuffer is Iris's terrain framebuffer: its depth is the world depth so far (the LOD only fills where no terrain was drawn)
            int depthTex, colourTex;
            if (ClientHooks.queryBoundPackTargets()) {
                depthTex = ClientHooks.cDepth;
                colourTex = ClientHooks.cColour;
            } else {
                var target = mc.getMainRenderTarget();
                depthTex = target.getDepthTextureId();
                colourTex = target.getColorTextureId();
            }
            vrs.renderOpaque(frameViewport, depthTex, colourTex);
            ClientHooks.afterDraw(vrs, frameCam, mc);
        } catch (Throwable t) {
            ClientHooks.onRenderFailure(t);
        } finally {
            if (guard != null) {
                try { guard.restore(); } catch (Throwable t) { Logger.error("GL state restore failed", t); }
            }
            if (ownGuard) GpuProfile.end();
        }
    }
}
