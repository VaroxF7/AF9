package me.cortex.voxy.client.core;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.gl.GlFramebuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.hierachical.NodeCleaner;
import me.cortex.voxy.client.core.rendering.post.FullscreenBlit;
import me.cortex.voxy.client.core.rendering.util.DepthFramebuffer;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.util.function.BooleanSupplier;

import static org.lwjgl.opengl.ARBComputeShader.glDispatchCompute;
import static org.lwjgl.opengl.ARBShaderImageLoadStore.glBindImageTexture;
import static org.lwjgl.opengl.GL11.GL_BLEND;
import static org.lwjgl.opengl.GL11.GL_ONE;
import static org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengl.GL11.GL_SRC_ALPHA;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11C.GL_NEAREST;
import static org.lwjgl.opengl.GL11C.GL_RGBA8;
import static org.lwjgl.opengl.GL14.glBlendFuncSeparate;
import static org.lwjgl.opengl.GL15.GL_READ_ONLY;
import static org.lwjgl.opengl.GL15.GL_WRITE_ONLY;
import static org.lwjgl.opengl.GL42C.GL_FRAMEBUFFER_BARRIER_BIT;
import static org.lwjgl.opengl.GL42C.GL_TEXTURE_FETCH_BARRIER_BIT;
import static org.lwjgl.opengl.GL42C.glMemoryBarrier;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL43.GL_DEPTH_STENCIL_TEXTURE_MODE;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.glTextureParameterf;

public class NormalRenderPipeline extends AbstractRenderPipeline {
    private GlTexture colourTex;
    private GlTexture colourSSAOTex;
    private final GlFramebuffer fbSSAO = new GlFramebuffer();
    //Track B Reverse-Z (-Dnoviux.reverseZ=true, off by default): 32-bit float depth, near = 1, far = 0
    private final boolean reverseZ = me.cortex.voxy.client.core.rendering.ReverseZ.REQUESTED;
    private final DepthFramebuffer fb = new DepthFramebuffer(this.reverseZ ? GL_DEPTH32F_STENCIL8 : GL_DEPTH24_STENCIL8);

    private final boolean useEnvFog;
    private final boolean useFade;
    private final FullscreenBlit finalBlit;

    private final Shader ssaoCompute = Shader.make()
            .defineIf("USE_REVERSE_Z", this.reverseZ)
            .add(ShaderType.COMPUTE, "voxy:post/ssao.comp")
            .compile();

    protected NormalRenderPipeline(AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        super(nodeManager, nodeCleaner, traversal, frexSupplier);
        this.useEnvFog = VoxyConfig.CONFIG.useEnvironmentalFog || VoxyConfig.CONFIG.followVanillaFog;
        this.useFade = VoxyConfig.CONFIG.fadeStyle > 0;
        this.finalBlit = new FullscreenBlit("voxy:post/blit_texture_depth_cutout.frag",
                a->a.defineIf("USE_ENV_FOG", this.useEnvFog).defineIf("HAS_FADE", this.useFade).define("EMIT_COLOUR").defineIf("USE_REVERSE_Z", this.reverseZ));
        if (this.reverseZ) {
            me.cortex.voxy.common.Logger.info("noviux: Reverse-Z on (no shader pipeline): GL_ZERO_TO_ONE + GL_DEPTH32F_STENCIL8 for the LOD stages");
        }
    }

    @Override
    public boolean isReverseZ() {
        return this.reverseZ;
    }

    @Override
    protected int setup(Viewport<?> viewport, int sourceFB, int srcWidth, int srcHeight) {
        if (this.colourTex == null || this.colourTex.getHeight() != viewport.height || this.colourTex.getWidth() != viewport.width) {
            if (this.colourTex != null) {
                this.colourTex.free();
                this.colourSSAOTex.free();
            }
            this.fb.resize(viewport.width, viewport.height);

            this.colourTex = new GlTexture().store(GL_RGBA8, 1, viewport.width, viewport.height);
            this.colourSSAOTex = new GlTexture().store(GL_RGBA8, 1, viewport.width, viewport.height);

            this.fb.framebuffer.bind(GL_COLOR_ATTACHMENT0, this.colourTex).verify();
            this.fbSSAO.bind(GL_DEPTH_STENCIL_ATTACHMENT, this.fb.getDepthTex()).bind(GL_COLOR_ATTACHMENT0, this.colourSSAOTex).verify();


            glTextureParameterf(this.colourTex.id, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourTex.id, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourSSAOTex.id, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameterf(this.colourSSAOTex.id, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTextureParameterf(this.fb.getDepthTex().id, GL_DEPTH_STENCIL_TEXTURE_MODE, GL_DEPTH_COMPONENT);
        }

        this.initDepthStencil(sourceFB, this.fb.framebuffer.id, viewport.width, viewport.height, viewport.width, viewport.height);

        return this.fb.getDepthTex().id;
    }

    @Override
    protected void postOpaquePreTranslucent(Viewport<?> viewport) {
        this.ssaoCompute.bind();
        try (var stack = MemoryStack.stackPush()) {
            long ptr = stack.nmalloc(4*4*4);
            viewport.MVP.getToAddress(ptr);
            nglUniformMatrix4fv(3, 1, false, ptr);//MVP
            viewport.MVP.invert(new Matrix4f()).getToAddress(ptr);
            nglUniformMatrix4fv(4, 1, false, ptr);//invMVP
        }


        glUniform2i(5, viewport.width, viewport.height);
        glBindImageTexture(0, this.colourSSAOTex.id, 0, false,0, GL_WRITE_ONLY, GL_RGBA8);
        glBindTextureUnit(1, this.fb.getDepthTex().id);
        glBindTextureUnit(2, this.colourTex.id);

        glDispatchCompute((viewport.width+7)/8, (viewport.height+7)/8, 1);
        //The translucent LOD blends into colourSSAOTex as a framebuffer attachment and finish() samples it: the image stores must land first
        glMemoryBarrier(GL_FRAMEBUFFER_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
        glBindImageTexture(0, 0, 0, false, 0, GL_READ_ONLY, GL_RGBA8);

        glBindFramebuffer(GL_FRAMEBUFFER, this.fbSSAO.id);
    }

    @Override
    protected void finish(Viewport<?> viewport, int sourceFrameBuffer, int srcWidth, int srcHeight) {
        this.finalBlit.bind();
        if (this.useEnvFog) {
            //Noviux LOD haze: nothing before the start distance (settings, default 15 chunks), then a ramp to 100% at the edge of the LOD distance,
            // so near and mid LODs look like the normal terrain and the far LODs fade into the fog / sky colour instead of a hard horizon.
            // The vanilla chunks get the same fog where it reaches them (ClientHooks.onFog), so there is no step between terrain and LODs.
            float[] haze = me.cortex.voxy.forge.ClientHooks.hazeRange();
            float start = haze[0], end = haze[1], curve = haze[2], base = 0.0f;
            boolean inFluid = false;
            try { inFluid = Minecraft.getInstance().gameRenderer.getMainCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE; } catch (Throwable ignored) {}
            if (VoxyConfig.CONFIG.followVanillaFog) {
                //fog compat: exactly the vanilla linear fog with the start/end/colour currently set (fogParameters), nothing when it was pushed out
                start = viewport.fogParameters.environmentalStart();
                end = viewport.fogParameters.environmentalEnd();
                curve = 1.0f;
                base = 0.0f;
            } else if (inFluid) {
                //in water / lava / powder snow: vanilla's own close fog, linear
                start = viewport.fogParameters.environmentalStart();
                end = Math.max(viewport.fogParameters.environmentalEnd(), start + 1.0f);
                curve = 1.0f;
                base = 0.0f;
            }
            //Distant Horizons style extras (Noviux haze only, never for vanilla's own fog values): the distance is measured like vanilla's terrain fog (a
            // cylinder: horizontal distance or height, whichever is larger), the colour above the horizon turns into the sky colour and terrain higher than
            // the camera sits in thinner fog. extra = {cylinder 0/1, sky blend 0/1, height thinning 0..1}
            float cylinder = inFluid ? 0f : 1f, skyBlend = 0f, heightThin = 0f;
            float skyR = viewport.fogParameters.red(), skyG = viewport.fogParameters.green(), skyB = viewport.fogParameters.blue();
            if (!VoxyConfig.CONFIG.followVanillaFog && !inFluid) {
                heightThin = Math.max(0, Math.min(100, VoxyConfig.CONFIG.hazeHeightThinPercent)) / 100f;
                try {
                    var mcl = Minecraft.getInstance();
                    if (VoxyConfig.CONFIG.hazeSkyBlend && mcl.level != null && mcl.level.dimensionType().hasSkyLight() && !mcl.level.dimensionType().hasCeiling()) {
                        var sky = mcl.level.getSkyColor(mcl.gameRenderer.getMainCamera().getPosition(), mcl.getFrameTime());
                        skyR = (float) sky.x; skyG = (float) sky.y; skyB = (float) sky.z;
                        skyBlend = 1f;
                    }
                } catch (Throwable ignored) {}
            }
            glUniform3f(9, cylinder, skyBlend, heightThin);
            glUniform3f(10, skyR, skyG, skyB);
            float invEndFogDelta = 1f/Math.max(end-start, 1.0f);
            glUniform3f(4, end, invEndFogDelta, -start*invEndFogDelta);
            glUniform3f(5, viewport.fogParameters.red(), viewport.fogParameters.green(), viewport.fogParameters.blue());
            glUniform2f(8, curve, base);
        }
        if (this.useFade) {
            int MODE = 1;//0:off, 1:xz, 2:xyz
            float rd = VoxyConfig.CONFIG.sectionRenderDistance*16*32 - (float)Math.sqrt(32*32);
            float vanillaRd = VoxyRenderSystem.getVanillaRenderDistance();
            float band = Math.max(0.01f, Math.min(0.6f, VoxyConfig.CONFIG.fadeBand));
            float fstart = Math.max(vanillaRd, rd*(1.0f-band));
            float fend = Math.max(vanillaRd, rd);
            float scale = 1.0f/(fend-fstart);
            glUniform4f(6, MODE, (-fstart)*scale, scale, 0);
        }
        glUniform2f(7, VoxyConfig.CONFIG.lodAntiAliasing ? 1f : 0f, 1f);

        me.cortex.voxy.forge.NoviuxClouds.publishLodDepth(this.fb.getDepthTex().id, viewport.width, viewport.height, new Matrix4f(viewport.MVP), this.reverseZ, this.reverseZ);//Track B Reverse-Z: reverse + zero to one
        glBindTextureUnit(3, this.colourSSAOTex.id);

        //Do alpha blending

        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        AbstractRenderPipeline.transformBlitDepth(this.finalBlit, this.fb.getDepthTex().id, sourceFrameBuffer, viewport, new Matrix4f(viewport.vanillaProjection).mul(viewport.modelView));
        glDisable(GL_BLEND);
        //glBlitNamedFramebuffer(this.fbSSAO.id, sourceFrameBuffer, 0,0, viewport.width, viewport.height, 0,0, viewport.width, viewport.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    @Override
    public void setupAndBindOpaque(Viewport<?> viewport) {
        this.fb.bind();
    }

    @Override
    public void setupAndBindTranslucent(Viewport<?> viewport) {
        glBindFramebuffer(GL_FRAMEBUFFER, this.fbSSAO.id);
    }

    @Override
    public void free() {
        this.finalBlit.delete();
        this.ssaoCompute.free();
        this.fb.free();
        this.fbSSAO.free();
        if (this.colourTex != null) {
            this.colourTex.free();
            this.colourSSAOTex.free();
        }
        super.free0();
    }
}
