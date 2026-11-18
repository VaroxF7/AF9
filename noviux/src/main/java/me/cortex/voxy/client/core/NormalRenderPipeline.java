package me.cortex.voxy.client.core;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.gl.GlFramebuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.hierachical.NodeCleaner;
import me.cortex.voxy.client.core.rendering.post.FullscreenBlit;
import me.cortex.voxy.client.core.util.GPUTiming;
import org.joml.Matrix4f;

import java.util.List;
import java.util.function.BooleanSupplier;

import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL43.GL_DEPTH_STENCIL_TEXTURE_MODE;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.glTextureParameterf;

public class NormalRenderPipeline extends AbstractRenderPipeline {
    private GlTexture colourTex;
    private GlTexture colourSSAOTex;
    private final GlFramebuffer fbSSAO = new GlFramebuffer();

    private final FogMode fogMode;
    private final FullscreenBlit finalBlit;

    private final SSAO ssao;

    public enum FogMode {
        FOG_AND_FADE(false, true, true),
        FOG(false, true, false),
        FADE(true, false, true),
        OFF(true, false, false);
        public final boolean removesVanillaEnvFog;
        public final boolean hasFog;
        public final boolean hasFade;

        FogMode(boolean removesVanillaEnvFog, boolean hasFog, boolean hasFade) {
            this.removesVanillaEnvFog = removesVanillaEnvFog;
            this.hasFog = hasFog;
            this.hasFade = hasFade;
        }
    }

    protected NormalRenderPipeline(RenderProperties properties, AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        super(properties, nodeManager, nodeCleaner, traversal, frexSupplier, false);
        this.fogMode = VoxyConfig.CONFIG.getFogMode();
        this.finalBlit = new FullscreenBlit(properties, "voxy:post/blit_texture_depth_cutout.frag",
                a->a.defineIf("HAS_FOG", this.fogMode.hasFog)
                        .defineIf("HAS_FADE", this.fogMode.hasFade).define("EMIT_COLOUR"));


        this.ssao = SSAO.createSSAO(properties, VoxyConfig.CONFIG.getSSAOMode());
    }

    @Override
    protected int setup(Viewport<?> viewport, int sourceDepthTex, int srcWidth, int srcHeight) {
        if (this.colourTex == null || this.colourTex.getHeight() != viewport.height || this.colourTex.getWidth() != viewport.width) {
            if (this.colourTex != null) {
                this.colourTex.free();
                this.colourSSAOTex.free();
            }
            this.fb.resize(viewport.width, viewport.height);

            this.colourTex = new GlTexture().store(GL_RGBA8, 1, viewport.width, viewport.height);
            this.colourSSAOTex = new GlTexture().store(GL_RGBA8, 1, viewport.width, viewport.height);

            this.fb.framebuffer.bind(GL_COLOR_ATTACHMENT0, this.colourTex).verify();
            this.fbSSAO.bind(this.fb.getDepthAttachmentType(), this.fb.getDepthTex()).bind(GL_COLOR_ATTACHMENT0, this.colourSSAOTex).verify();


            glTextureParameterf(this.colourTex.id, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourTex.id, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourSSAOTex.id, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourSSAOTex.id, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTextureParameterf(this.fb.getDepthTex().id, GL_DEPTH_STENCIL_TEXTURE_MODE, GL_DEPTH_COMPONENT);
        }

        this.initDepthStencil(viewport, sourceDepthTex, this.fb.framebuffer.id, srcWidth, srcHeight, viewport.width, viewport.height);
        return this.fb.getDepthTex().id;
    }

    @Override
    protected void postOpaquePreTranslucent(Viewport<?> viewport, int sourceDepthTexture) {
        if (this.ssao == null) {//SSAO off: everything keeps drawing into the plain colour target
            return;
        }
        GPUTiming.INSTANCE.marker("ao");
        this.ssao.computeSSAO(viewport, this.colourSSAOTex, this.colourTex, this.fb.getDepthTex(), sourceDepthTexture);
        if (this.ssao != null) glBindFramebuffer(GL_FRAMEBUFFER, this.fbSSAO.id);
    }

    @Override
    protected void finish(Viewport<?> viewport, int sourceDepthTexture, int outputFramebuffer, int srcWidth, int srcHeight) {
        if (me.cortex.voxy.forge.VoxyDebug.dump) {
            me.cortex.voxy.forge.VoxyDebug.dump = false;
            me.cortex.voxy.forge.VoxyDebug.dumpTexture(this.colourSSAOTex.id, "voxy-colour-ssao.png");
            me.cortex.voxy.forge.VoxyDebug.dumpTexture(this.colourTex.id, "voxy-colour.png");
        }
        me.cortex.voxy.forge.NoviuxClouds.publishLodDepth(this.fb.getDepthTex().id, viewport.width, viewport.height, new Matrix4f(viewport.MVP), this.properties.isReverseZ(), this.properties.isZero2One());
        this.finalBlit.bind();
        boolean envFog = VoxyConfig.CONFIG.useEnvironmentalFog;
        //the old rule (all LOD hidden by vanilla fog) only applies to vanilla fog on the LODs, never to Voxy's environmental fog
        boolean fogCoversAllRendering = !envFog && viewport.fogParameters.environmentalEnd()<VoxyRenderSystem.getVanillaRenderDistance();

        if (this.fogMode.hasFog) {
            //Voxy 0.2.6 environmental fog, 1:1: lerp = clamp(min(dist, endDistance)*invDelta + |start|*invDelta), endDistance = 1.5 * view distance, mixed into the LOD colour.
            // 1.21's atmospheric fog is start -8, end half the view distance (when the camera is in a fluid vanilla's own close fog values are used)
            float vd = VoxyRenderSystem.getVanillaRenderDistance();
            float start = -8.0f, end = vd * 0.5f;
            boolean inFluid = false;
            try { inFluid = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE; } catch (Throwable ignored) {}
            if (inFluid) {
                start = viewport.fogParameters.environmentalStart();
                end = viewport.fogParameters.environmentalEnd();
            }
            if (Math.abs(end-start)>1 && end < 1.0e7f) {
                float invEndFogDelta = 1f / (end - start);
                float endDistance = vd * 1.5f;
                float startDelta = Math.abs(start) * invEndFogDelta;
                glUniform4f(4, invEndFogDelta, startDelta, Math.max(0f, Math.min(1f, endDistance*invEndFogDelta+startDelta)), 0);
                glUniform4f(5, viewport.fogParameters.red(), viewport.fogParameters.green(), viewport.fogParameters.blue(), 1f);
            } else {
                glUniform4f(4, 0, 0, 0, 0);
                glUniform4f(5, 0, 0, 0, 0);
            }
        }
        if (this.fogMode.hasFade && VoxyConfig.CONFIG.fadeStyle > 0) {
            //TODO: this should be a compile time define
            int MODE = 1;//0:off, 1:xz, 2:xyz
            float rd = VoxyConfig.CONFIG.sectionRenderDistance*16*32 - (float)Math.sqrt(MODE>1?32*32*32:32*32);
            //fade out before the end of the ingested data so the open edge of the data (exposed unlit cliff faces) is never visible
            float vanillaRd = VoxyRenderSystem.getVanillaRenderDistance();
            float band = Math.max(0.01f, Math.min(0.6f, VoxyConfig.CONFIG.fadeBand));
            float start = Math.max(vanillaRd, rd*(1.0f-band));
            float end = Math.max(vanillaRd, rd);

            float scale = 1.0f/(end-start);
            glUniform4f(6, MODE, (-start)*scale, scale, 0);
        }

        glUniform2f(7, VoxyConfig.CONFIG.lodAntiAliasing ? 1f : 0f, 1f);
        glBindTextureUnit(3, this.ssao == null ? this.colourTex.id : this.colourSSAOTex.id);

        //Do alpha blending
        //Unbelievably jank hack, only blit out to the framebuffer if we are rendering fog
        if (!fogCoversAllRendering) {
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            boolean seam = me.cortex.voxy.forge.SeamFade.blitActive();
            glUniform4f(8, me.cortex.voxy.forge.SeamFade.start, me.cortex.voxy.forge.SeamFade.end, seam ? 1f : 0f, 0f);//main pass: the fade band is left to the second pass
            AbstractRenderPipeline.transformBlitDepth(this.finalBlit, this.fb.getDepthTex().id, outputFramebuffer, viewport, new Matrix4f(viewport.vanillaProjection).mul(viewport.modelView));
            if (seam) {//second pass: LOD alpha blended over the vanilla terrain in the fade band, no depth test and no depth write (vanilla depth stays as it is)
                this.finalBlit.bind();
                glUniform4f(8, me.cortex.voxy.forge.SeamFade.start, me.cortex.voxy.forge.SeamFade.end, 2f, 0f);
                glBindFramebuffer(GL_FRAMEBUFFER, outputFramebuffer);
                glDisable(GL_STENCIL_TEST);
                glDisable(GL_DEPTH_TEST);
                glDepthMask(false);
                this.finalBlit.blit();
                glDepthMask(true);
                glUniform4f(8, 0f, 0f, 0f, 0f);
            }
            glDisable(GL_BLEND);
        } else {
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_DEPTH_TEST);
        }
        //glBlitNamedFramebuffer(this.fbSSAO.id, sourceFrameBuffer, 0,0, viewport.width, viewport.height, 0,0, viewport.width, viewport.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    private static float vanillaRdFor() {
        return VoxyRenderSystem.getVanillaRenderDistance() + 32;
    }

    @Override
    public void setupAndBindOpaque(Viewport<?> viewport) {
        this.fb.bind();
    }

    @Override
    public void setupAndBindTranslucent(Viewport<?> viewport) {
        glBindFramebuffer(GL_FRAMEBUFFER, this.ssao == null ? this.fb.framebuffer.id : this.fbSSAO.id);
    }

    @Override
    public void free() {
        this.finalBlit.delete();
        if (this.ssao != null) this.ssao.free();
        this.fbSSAO.free();
        if (this.colourTex != null) {
            this.colourTex.free();
            this.colourSSAOTex.free();
        }
        super.free0();
    }

    @Override
    public void addDebug(List<String> debug) {
        super.addDebug(debug);
        if (this.ssao != null) this.ssao.addDebugInfo(debug); else debug.add("SSAO: off");
    }
}
