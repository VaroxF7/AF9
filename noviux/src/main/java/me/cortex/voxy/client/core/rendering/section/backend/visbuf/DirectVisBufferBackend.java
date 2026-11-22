package me.cortex.voxy.client.core.rendering.section.backend.visbuf;

import me.cortex.voxy.client.VoxyClient;
import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlVertexArray;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.post.FullscreenBlit;
import me.cortex.voxy.client.core.rendering.section.MDICSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.MDICViewport;
import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshShaderBackend;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.util.LightmapLutUbo;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

import java.util.List;

import static org.lwjgl.opengl.ARBIndirectParameters.GL_PARAMETER_BUFFER_ARB;
import static org.lwjgl.opengl.ARBIndirectParameters.glMultiDrawElementsIndirectCountARB;
import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL20C.glUniform1f;
import static org.lwjgl.opengl.GL20C.glUniform2i;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL32C.GL_FIRST_VERTEX_CONVENTION;
import static org.lwjgl.opengl.GL32C.glProvokingVertex;
import static org.lwjgl.opengl.GL33C.glBindSampler;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.*;
import static org.lwjgl.opengl.GL45C.*;

/**
 * Phase 3 Visibility Buffer backend ({@code -Dnoviux.backend=visbuf}, no-shader pipeline only):
 * <ul>
 *     <li>Ping-pong {@code prevPositionBuffer} preserves last frame's opaque draw positions across {@code buildDrawCalls},
 *     eliminating the double resolve and second visTex clear;</li>
 *     <li>Single-pass {@link FusedResolvePass} resolves opaque + temporal visibility + inline SSAO directly into
 *     {@code colourSSAOTex} using {@link LightmapLutUbo} (eliminating {@code ssaoCompute} and {@code colourTex} round-trips);</li>
 *     <li>Tier 3B 1-pass {@code GL_NV_shader_atomic_int64} compute software rasterizer ({@code -Dnoviux.visbufSwRast=true},
 *     auto-enabled on both NVIDIA RTX and AMD RX 9000) rasterizes &lt;= 4x4 px Far-Solid micro-quads with zero 2x2 helper-lane waste.</li>
 * </ul>
 */
public class DirectVisBufferBackend extends MDICSectionRenderer {
    private static final int NONE = 0xFFFFFFFF;
    private static final int[] CLEAR_NONE = {NONE, NONE, NONE, NONE};
    private static final int MAX_HW_CMDS = 400_000;
    private static final int MAX_SW_WORK = 1 << 19;        // 512K work items = 32M micro-quads
    private static final int MAX_SW_QUADS = 1 << 21;       // 2M surviving micro-quads (16 MB table)
    private static final int MAX_OVERFLOW_QUADS = 1 << 20; // 1M large merged quads overflowing from SW sections
    private static final int MAX_OVERFLOW_CHUNKS = (MAX_OVERFLOW_QUADS / 16380) + 2;

    private final boolean swRastEnabled;
    private final Shader visShader;
    private final Shader visSuperOverflowShader;
    private final FusedResolvePass resolve;
    private final LightmapLutUbo lightmapLut = new LightmapLutUbo();
    private final GlBuffer prevPositionBuffer = new GlBuffer(HierarchicalOcclusionTraverser.MAX_QUEUE_SIZE * 8L).zero();

    // Tier 3B SW micro-quad rasterizer resources (allocated only when swRastEnabled)
    private final Shader swClassifyShader;
    private final Shader swRastShader;
    private final Shader swFinalizeShader;
    private final FullscreenBlit swMergeBlit;
    private final GlBuffer swState;
    private final GlBuffer hwCmdBuffer;
    private final GlBuffer swWorkBuffer;
    private final GlBuffer swQuadTable;
    private final GlBuffer hwOverflowRefs;
    private final GlBuffer hwOverflowCmds;
    private GlBuffer swDepthVisBuf;
    private long swPixelCap;

    private int fbo;
    private int visTex;
    private int width, height;
    private int boundDepthTex = -1;
    private boolean visReadyThisFrame;

    public DirectVisBufferBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
        var level = Minecraft.getInstance().level;
        boolean darkened = level != null && level.effects().constantAmbientLight();
        boolean reverseZ = pipeline.isReverseZ();

        this.visShader = Shader.make()
                .define("VISBUFFER")
                .defineIf("USE_REVERSE_Z", reverseZ)
                .defineIf("DARKENED_TINTING", darkened)
                .addSource(ShaderType.VERTEX, ShaderLoader.parse("voxy:lod/gl46/quads3.vert"))
                .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                .compile();
        this.resolve = new FusedResolvePass(darkened, reverseZ);
        this.fbo = glCreateFramebuffers();

        boolean wantsSw = Capabilities.INSTANCE.INT64_t && Capabilities.INSTANCE.shaderAtomicInt64
                && Boolean.parseBoolean(System.getProperty("noviux.visbufSwRast", "true").trim());
        this.swRastEnabled = wantsSw;
        if (wantsSw) {
            this.visSuperOverflowShader = Shader.make()
                    .define("VISBUFFER")
                    .define("SUPERBATCH")
                    .define("NO_BOUND_TEST")
                    .defineIf("USE_REVERSE_Z", reverseZ)
                    .defineIf("DARKENED_TINTING", darkened)
                    .addSource(ShaderType.VERTEX, ShaderLoader.parse("voxy:lod/gl46/quads3.vert"))
                    .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                    .compile();
            this.swClassifyShader = Shader.make()
                    .add(ShaderType.COMPUTE, "voxy:lod/visbuf/swclassify.comp")
                    .compile();
            this.swRastShader = Shader.make()
                    .defineIf("USE_REVERSE_Z", reverseZ)
                    .add(ShaderType.COMPUTE, "voxy:lod/visbuf/swrast.comp")
                    .compile();
            this.swFinalizeShader = Shader.make()
                    .add(ShaderType.COMPUTE, "voxy:lod/visbuf/swfinalize.comp")
                    .compile();
            this.swMergeBlit = new FullscreenBlit("voxy:post/fullscreen2.vert", "voxy:lod/visbuf/swmerge.frag",
                    b -> b.defineIf("USE_REVERSE_Z", reverseZ));
            this.swState = new GlBuffer(64).zero();
            this.hwCmdBuffer = new GlBuffer((long) MAX_HW_CMDS * 20L).zero();
            this.swWorkBuffer = new GlBuffer((long) MAX_SW_WORK * 16L).zero();
            this.swQuadTable = new GlBuffer((long) MAX_SW_QUADS * 8L).zero();
            this.hwOverflowRefs = new GlBuffer((long) MAX_OVERFLOW_QUADS * 8L).zero();
            this.hwOverflowCmds = new GlBuffer((long) MAX_OVERFLOW_CHUNKS * 20L).zero();
        } else {
            this.visSuperOverflowShader = null;
            this.swClassifyShader = null;
            this.swRastShader = null;
            this.swFinalizeShader = null;
            this.swMergeBlit = null;
            this.swState = null;
            this.hwCmdBuffer = null;
            this.swWorkBuffer = null;
            this.swQuadTable = null;
            this.hwOverflowRefs = null;
            this.hwOverflowCmds = null;
        }

        Logger.info("noviux: Phase 3 DirectVisBufferBackend on (single-pass fused material+SSAO resolve, LightmapLutUbo, swMicroRast64=" + this.swRastEnabled + ")");
    }

    @Override
    public boolean handlesSsaoResolve() {
        return this.visReadyThisFrame;
    }

    @Override
    public void runFusedSsaoResolve(MDICViewport viewport, int depthTex, int colourSsaoTex) {
        if (!this.visReadyThisFrame || this.visTex == 0) {
            return;
        }
        this.bindRenderingBuffers(viewport);
        this.lightmapLut.bindUbo(1);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, this.prevPositionBuffer.id);
        var sceneMvp = new Matrix4f(viewport.MVP).translate(-viewport.innerTranslation.x, -viewport.innerTranslation.y, -viewport.innerTranslation.z);
        this.resolve.resolveWithSsao(this.visTex, depthTex, colourSsaoTex, this.width, this.height, sceneMvp, viewport.MVP);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(1, 0);
        glBindTextureUnit(1, 0);
    }

    private boolean prepareTarget(MDICViewport viewport) {
        this.pipeline.setupAndBindOpaque(viewport);
        int pipelineFb = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int depthTex = glGetNamedFramebufferAttachmentParameteri(pipelineFb, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        if (depthTex == 0) return false;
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

            if (this.swRastEnabled) {
                long pixels = (long) this.width * (long) this.height;
                if (this.swDepthVisBuf == null || pixels > this.swPixelCap) {
                    if (this.swDepthVisBuf != null) this.swDepthVisBuf.free();
                    this.swDepthVisBuf = new GlBuffer(pixels * 8L).zero();
                    this.swPixelCap = pixels;
                }
            }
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
        glBindFramebuffer(GL_FRAMEBUFFER, this.fbo);
        return true;
    }

    private void drawPass(MDICViewport viewport, int firstCmd, boolean temporal, int maxDraws, int passBit) {
        if (this.swRastEnabled && this.swDepthVisBuf != null) {
            this.drawHybridSwHwPass(viewport, firstCmd, temporal, maxDraws, passBit);
        } else {
            long indirectOffset = (long) firstCmd * 20L;
            long countOffset = temporal ? 20L : 12L;
            this.drawVisHw(viewport, viewport.drawCallBuffer.id, viewport.drawCountCallBuffer.id, indirectOffset, countOffset, maxDraws, passBit);
        }
    }

    private void drawHybridSwHwPass(MDICViewport viewport, int firstCmd, boolean temporal, int maxDraws, int passBit) {
        // 1. Clear state & SW 64-bit depth+vis buffer
        nglClearNamedBufferSubData(this.swState.id, GL_R32UI, 0, 32, GL_RED_INTEGER, GL_UNSIGNED_INT, 0);
        long pixels = (long) this.width * (long) this.height;
        nglClearNamedBufferSubData(this.swDepthVisBuf.id, GL_R32UI, 0, pixels * 8L, GL_RED_INTEGER, GL_UNSIGNED_INT, 0);

        boolean depthBoundEmpty = VoxyClient.disableSodiumChunkRender() || IrisUtil.irisShadowActive();
        float dMaxSq = MeshShaderBackend.computeFarSplitDistanceSq(VoxyRenderSystem.getVanillaRenderDistance(), true, depthBoundEmpty);
        // Approximate pixels per unit at distance 1: m11 * height * 0.5 -> divide by 4 px threshold
        float focalPx = Math.abs(viewport.MVP.m11()) * (this.height * 0.5f);
        float microDistScale = Math.max(16.0f, focalPx * 0.25f);

        // 2. Classify commands into HW draws vs SW micro-quad work items
        this.swClassifyShader.bind();
        glUniform1ui(0, firstCmd);
        glUniform1ui(1, temporal ? 1 : 0);
        glUniform1f(2, dMaxSq);
        glUniform1f(3, microDistScale);
        glUniform1ui(4, MAX_HW_CMDS);
        glUniform1ui(5, MAX_SW_WORK);
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.swState.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.drawCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.drawCountCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, this.hwCmdBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.indirectLookupBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, this.swWorkBuffer.id);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT);
        glDispatchCompute((maxDraws + 63) / 64, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);

        // 3. Build SW indirect dispatch args
        this.swFinalizeShader.bind();
        glUniform1ui(0, 0);
        glUniform1ui(1, MAX_SW_WORK);
        glUniform1ui(2, MAX_OVERFLOW_QUADS);
        glUniform1ui(3, MAX_OVERFLOW_CHUNKS);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.swState.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.hwOverflowCmds.id);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);

        // 4. Execute 1-pass 64-bit atomicMax SW micro-quad rasterizer
        this.swRastShader.bind();
        glUniform2i(0, this.width, this.height);
        glUniform1ui(1, passBit);
        glUniform1ui(2, MAX_SW_QUADS);
        glUniform1ui(3, MAX_OVERFLOW_QUADS);
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.swState.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.geometryManager.getGeometryBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, this.swWorkBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.modelStore.getModelBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, this.swDepthVisBuf.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.positionScratchBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, this.swQuadTable.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 7, this.hwOverflowRefs.id);
        glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, this.swState.id);
        glDispatchComputeIndirect(16L); // swDispatchX at byte offset 16
        glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, 0);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);

        // 5. Build HW overflow indirect commands for any >4x4 px merged quads from SW sections
        this.swFinalizeShader.bind();
        glUniform1ui(0, 1);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.swState.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.hwOverflowCmds.id);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);

        // 6. Draw HW sections (Near, Cutout, close Far-Solid)
        this.drawVisHw(viewport, this.hwCmdBuffer.id, this.swState.id, 0L, 0L, maxDraws, passBit);

        // 7. Draw large-quad overflow from SW sections (SuperBatch VisBuffer)
        this.drawOverflowHw(viewport, passBit);

        // 8. Merge SW 64-bit depth+vis winners into hardware depthTex + visTex with hardware depth & stencil test
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(true);
        glBindFramebuffer(GL_FRAMEBUFFER, this.fbo);
        this.swMergeBlit.bind();
        glUniform2i(0, this.width, this.height);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, this.swDepthVisBuf.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, this.swQuadTable.id);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_FRAMEBUFFER_BARRIER_BIT);
        this.swMergeBlit.blit();
        glEnable(GL_CULL_FACE);
    }

    private void drawVisHw(MDICViewport viewport, int cmdBufId, int countBufId, long indirectOffset, long countOffset, int maxDraws, int passBit) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        this.visShader.bind();
        glUniform1ui(0, passBit);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.bindRenderingBuffers(viewport);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, cmdBufId);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, countBufId);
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

    private void drawOverflowHw(MDICViewport viewport, int passBit) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        this.visSuperOverflowShader.bind();
        glUniform1ui(0, passBit);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.bindRenderingBuffers(viewport);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.hwOverflowRefs.id);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, this.hwOverflowCmds.id);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, this.swState.id);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        glProvokingVertex(GL_FIRST_VERTEX_CONVENTION);
        glMultiDrawElementsIndirectCountARB(GL_TRIANGLES, GL_UNSIGNED_SHORT, 0L, 28L, MAX_OVERFLOW_CHUNKS, 0);
        glEnable(GL_CULL_FACE);
        glBindVertexArray(0);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(1, 0);
        glBindTextureUnit(1, 0);
    }

    @Override
    public void renderOpaque(MDICViewport viewport) {
        this.visReadyThisFrame = false;
        if (this.geometryManager.getSectionCount() == 0) return;
        this.uploadUniformBuffer(viewport);
        this.lightmapLut.update();
        if (!this.prepareTarget(viewport)) {
            super.renderOpaque(viewport);
            return;
        }
        // Clear visTex ONCE per frame (opaque + temporal share it; resolved ONCE in runFusedSsaoResolve!)
        glClearNamedFramebufferuiv(this.fbo, GL_COLOR, 0, CLEAR_NONE);
        this.drawPass(viewport, 0, false, Math.min((int) (this.geometryManager.getSectionCount() * 4.4 + 128), MAX_HW_CMDS), 0);
        this.visReadyThisFrame = true;
        this.pipeline.setupAndBindOpaque(viewport);
    }

    @Override
    public void buildDrawCalls(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() != 0) {
            // Preserve last frame's opaque draw positions before cmdgen rewrites viewport.positionScratchBuffer
            glCopyNamedBufferSubData(viewport.positionScratchBuffer.id, this.prevPositionBuffer.id, 0L, 0L, this.prevPositionBuffer.size());
            glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        }
        super.buildDrawCalls(viewport);
    }

    @Override
    public void renderTemporal(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        if (!this.visReadyThisFrame || this.visTex == 0 || !this.prepareTarget(viewport)) {
            super.renderTemporal(viewport);
            return;
        }
        this.drawPass(viewport, TEMPORAL_OFFSET, true, Math.min(this.geometryManager.getSectionCount(), 100_000), 1);
        this.pipeline.setupAndBindOpaque(viewport);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: Phase 3 VisBuffer (1-pass fused SSAO" + (this.swRastEnabled ? "+swRast64" : "") + ")");
    }

    @Override
    public void free() {
        super.free();
        this.visShader.free();
        this.resolve.free();
        this.lightmapLut.free();
        this.prevPositionBuffer.free();
        if (this.swRastEnabled) {
            this.visSuperOverflowShader.free();
            this.swClassifyShader.free();
            this.swRastShader.free();
            this.swFinalizeShader.free();
            this.swMergeBlit.delete();
            this.swState.free();
            this.hwCmdBuffer.free();
            this.swWorkBuffer.free();
            this.swQuadTable.free();
            this.hwOverflowRefs.free();
            this.hwOverflowCmds.free();
            if (this.swDepthVisBuf != null) this.swDepthVisBuf.free();
        }
        if (this.visTex != 0) glDeleteTextures(this.visTex);
        glDeleteFramebuffers(this.fbo);
    }
}
