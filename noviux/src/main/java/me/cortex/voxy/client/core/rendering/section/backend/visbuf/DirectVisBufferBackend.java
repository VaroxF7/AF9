package me.cortex.voxy.client.core.rendering.section.backend.visbuf;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.gl.GlVertexArray;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.MDICSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.MDICViewport;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

import java.util.List;

import static org.lwjgl.opengl.ARBIndirectParameters.GL_PARAMETER_BUFFER_ARB;
import static org.lwjgl.opengl.ARBIndirectParameters.glMultiDrawElementsIndirectCountARB;
import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL32C.GL_FIRST_VERTEX_CONVENTION;
import static org.lwjgl.opengl.GL32C.glProvokingVertex;
import static org.lwjgl.opengl.GL33C.glBindSampler;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
import static org.lwjgl.opengl.GL45C.*;

/**
 * Track B: visibility buffer backend ({@code -Dnoviux.backend=visbuf}, no-shader pipeline only, off by default).
 * <p>
 * The opaque and temporal LOD draws (the legacy per-section commands from cmdgen) write only depth and a {@code GL_RG32UI} visibility value
 * {@code (quad index, draw id)} into an attachment that shares the pipeline's depth-stencil texture (vanilla mask, Hi-Z input and SSAO depth
 * are unchanged). The vanilla bound and cut-out discards stay in the raster so the depth is exact. After the temporal draw
 * {@link FusedResolvePass} shades every visible pixel once into the pipeline's colour texture. Translucent geometry keeps the legacy path.
 * <p>
 * RG32UI instead of the planned R32UI: a quad index alone does not identify the section (its position comes from the draw id), and both do
 * not fit 32 bits with 16 bit per-section quad counts. 8 bytes per pixel (29 MB at 2560x1440).
 * <p>
 * Partial (see TRACK-B-REPORT §7): SSAO, fog, edge fade, LOD-AA and saturation are not fused into the resolve yet.
 */
public class DirectVisBufferBackend extends MDICSectionRenderer {
    private static final int NONE = 0xFFFFFFFF;
    private static final int[] CLEAR_NONE = {NONE, NONE, NONE, NONE};

    private final Shader visShader;
    private final FusedResolvePass resolve;

    private int fbo;
    private int visTex;
    private int width, height;
    private int boundDepthTex = -1;
    private int colourTex = -1;

    public DirectVisBufferBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
        boolean darkened = Minecraft.getInstance().level.effects().constantAmbientLight();
        this.visShader = Shader.make()
                .define("VISBUFFER")
                .defineIf("USE_REVERSE_Z", pipeline.isReverseZ())
                .defineIf("DARKENED_TINTING", darkened)
                .addSource(ShaderType.VERTEX, ShaderLoader.parse("voxy:lod/gl46/quads3.vert"))
                .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                .compile();
        this.resolve = new FusedResolvePass(darkened);
        this.fbo = glCreateFramebuffers();
        Logger.info("noviux: visibility buffer backend on (RG32UI + fused material resolve; SSAO/fog/AA still separate passes)");
    }

    /** (Re)builds the visibility framebuffer around the pipeline's current opaque depth-stencil texture; returns false if it cannot. */
    private boolean prepareTarget(MDICViewport viewport) {
        this.pipeline.setupAndBindOpaque(viewport);//binds the pipeline's opaque framebuffer
        int pipelineFb = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int depthTex = glGetNamedFramebufferAttachmentParameteri(pipelineFb, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        int colour = glGetNamedFramebufferAttachmentParameteri(pipelineFb, GL_COLOR_ATTACHMENT0, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        if (depthTex == 0 || colour == 0) return false;
        if (this.visTex == 0 || this.width != viewport.width || this.height != viewport.height) {
            if (this.visTex != 0) glDeleteTextures(this.visTex);
            this.visTex = glCreateTextures(GL_TEXTURE_2D);
            glTextureStorage2D(this.visTex, 1, GL_RG32UI, viewport.width, viewport.height);
            glTextureParameteri(this.visTex, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameteri(this.visTex, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glNamedFramebufferTexture(this.fbo, GL_COLOR_ATTACHMENT0, this.visTex, 0);
            this.width = viewport.width;
            this.height = viewport.height;
            this.boundDepthTex = -1;
        }
        if (this.boundDepthTex != depthTex) {
            int stencil = glGetNamedFramebufferAttachmentParameteri(pipelineFb, GL_STENCIL_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            glNamedFramebufferTexture(this.fbo, stencil == depthTex ? GL_DEPTH_STENCIL_ATTACHMENT : GL_DEPTH_ATTACHMENT, depthTex, 0);
            this.boundDepthTex = depthTex;
            if (glCheckNamedFramebufferStatus(this.fbo, GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                Logger.error("noviux: visibility buffer framebuffer incomplete");
                return false;
            }
        }
        this.colourTex = colour;
        glBindFramebuffer(GL_FRAMEBUFFER, this.fbo);
        return true;
    }

    private void drawVis(MDICViewport viewport, long indirectOffset, long countOffset, int maxDraws) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        this.visShader.bind();
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.bindRenderingBuffers(viewport);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, viewport.drawCallBuffer.id);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, viewport.drawCountCallBuffer.id);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        glProvokingVertex(GL_FIRST_VERTEX_CONVENTION);
        glMultiDrawElementsIndirectCountARB(GL_TRIANGLES, GL_UNSIGNED_SHORT, indirectOffset, countOffset, maxDraws, 0);
        glEnable(GL_CULL_FACE);
        glBindVertexArray(0);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(1, 0);
        glBindTextureUnit(1, 0);
    }

    @Override
    public void renderOpaque(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.uploadUniformBuffer(viewport);
        if (!this.prepareTarget(viewport)) {
            super.renderOpaque(viewport);
            return;
        }
        glClearNamedFramebufferuiv(this.fbo, GL_COLOR, 0, CLEAR_NONE);
        this.drawVis(viewport, 0, 4 * 3, Math.min((int) (this.geometryManager.getSectionCount() * 4.4 + 128), 400_000));
        //Resolve now: the visibility buffer holds draw ids of the commands built last frame, and positionBuffer[drawId] (the section of each
        // draw) still matches them only until buildDrawCalls rewrites it for this frame. Resolving after the temporal pass (as before) rebuilt
        // these pixels' quads in the wrong sections wherever the visible list had shifted: black cut-out pixels and wrong tints.
        this.resolveVisible(viewport);
        //The temporal pass gets its own resolve (with this frame's draw ids): start it from an empty visibility buffer
        glClearNamedFramebufferuiv(this.fbo, GL_COLOR, 0, CLEAR_NONE);
        this.pipeline.setupAndBindOpaque(viewport);
    }

    private void resolveVisible(MDICViewport viewport) {
        this.bindRenderingBuffers(viewport);
        var mvp = new Matrix4f(viewport.MVP).translate(-viewport.innerTranslation.x, -viewport.innerTranslation.y, -viewport.innerTranslation.z);
        this.resolve.resolve(this.visTex, this.colourTex, this.width, this.height, mvp);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(1, 0);
        glBindTextureUnit(1, 0);
    }

    @Override
    public void renderTemporal(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        if (this.visTex == 0 || !this.prepareTarget(viewport)) {
            super.renderTemporal(viewport);
            return;
        }
        this.drawVis(viewport, TEMPORAL_OFFSET * 5L * 4, 4 * 5, Math.min(this.geometryManager.getSectionCount(), 100_000));

        //Shade the pixels the temporal pass drew (this frame's draw ids, which positionBuffer now holds)
        this.resolveVisible(viewport);
        this.pipeline.setupAndBindOpaque(viewport);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: visibility buffer (partial fuse)");
    }

    @Override
    public void free() {
        super.free();
        this.visShader.free();
        this.resolve.free();
        if (this.visTex != 0) glDeleteTextures(this.visTex);
        glDeleteFramebuffers(this.fbo);
    }
}
