package me.cortex.voxy.client.core.rendering.section.backend.mdic;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlVertexArray;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.MDICSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.MDICViewport;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.util.DownloadStream;
import me.cortex.voxy.client.core.rendering.util.UploadStream;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryUtil;

import java.util.List;

import static org.lwjgl.opengl.ARBIndirectParameters.GL_PARAMETER_BUFFER_ARB;
import static org.lwjgl.opengl.ARBIndirectParameters.glMultiDrawElementsIndirectCountARB;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL20C.glUniform1f;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42.glMemoryBarrier;
import static org.lwjgl.opengl.GL43.*;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.nglClearNamedBufferSubData;
import static org.lwjgl.opengl.GL30C.GL_R32UI;
import static org.lwjgl.opengl.GL30C.GL_RED_INTEGER;

/**
 * Track B: SuperBatch MDIC backend ({@code -Dnoviux.backend=supermdic}, no-shader pipeline only; the default stays {@link MDICSectionRenderer}).
 * <p>
 * The legacy path draws one MDIC command per section face bucket (tens of thousands of draws of a few hundred quads), which breaks the
 * NGG primitive groups into tiny pieces. This backend keeps cmdgen as it is and adds three compute passes after it
 * (shaders/lod/superbatch/):
 * <ol>
 *     <li>{@code compact.comp}: every opaque / temporal command becomes a run in one of 4 batches (opaque/temporal x near/far) and reserves
 *     a contiguous range of quad references in it;</li>
 *     <li>{@code expand.comp}: the runs are expanded into per-quad references {@code (source quad, draw id)};</li>
 *     <li>{@code cmds.comp}: each batch becomes {@code ceil(quads / 16380)} draws over the shared 16 bit quad index buffer.</li>
 * </ol>
 * The vertex shader ({@code SUPERBATCH} in quads3.vert) reads the reference through the compacted vertex id. Same 8 byte quads, same
 * bindings as the legacy program plus SSBO 0 (free there). The far batches ({@code NO_BOUND_TEST}) skip the vanilla bound texel fetch:
 * their sections lie beyond {@code sqrt((R+17*sqrt2)^2 + (R+17)^2)} blocks (handoff 05, shared rule 4). A command that does not fit the
 * run or quad capacity goes unchanged into a fallback list drawn the legacy way, so an overflow costs speed, never holes.
 * Translucent geometry keeps the legacy sorted path.
 */
public class SuperBatchMDICBackend extends MDICSectionRenderer {
    private static final int BATCHES = 4;
    private static final int CHUNK_QUADS = 16380;//what SharedIndexBuffer.INSTANCE holds
    private static final int MAX_RUNS = 1 << 17;//per batch
    private static final int OPAQUE_MAX = TRANSLUCENT_OFFSET;//cmdgen's opaque command region
    private static final int TEMPORAL_MAX = 100_000;//cmdgen's temporal command region
    private static final int FALLBACK_CAP = OPAQUE_MAX;
    private static final int CMD_SIZE = 5 * 4;
    private static final int STATE_COUNTER_BYTES = 12 * 4;//batchQuadCount[4], batchRunCount[4], fallbackCount[2], overflowed, pad
    private static final int COMPACT_GROUPS = 1024;
    private static final int EXPAND_GROUPS = 2048;

    private final int[] batchBase = new int[BATCHES];
    private final int[] batchCap = new int[BATCHES];
    private final int maxChunks;

    private final GlBuffer state = new GlBuffer(256).zero();
    private final GlBuffer runs = new GlBuffer((long) BATCHES * MAX_RUNS * 16).zero();
    private final GlBuffer quadRefs;
    private final GlBuffer superCmds;
    private final GlBuffer superCounts = new GlBuffer(64).zero();//drawCounts[4], fallbackDrawCounts[2]
    private final GlBuffer fallbackCmds = new GlBuffer(2L * FALLBACK_CAP * CMD_SIZE).zero();

    private final Shader compactShader;
    private final Shader expandShader;
    private final Shader cmdsShader;
    private final Shader legacyShader;//per section commands of the fallback lists
    private final Shader nearShader;
    private final Shader farShader;
    private final boolean farSplit = !Boolean.getBoolean("noviux.supermdic.noFarSplit");

    private boolean warnedOverflow;
    private long frame;

    public SuperBatchMDICBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
        long maxQuads = Math.max(1 << 18, Long.getLong("noviux.supermdic.maxQuads", 1L << 22));
        //opaque near 1/4, opaque far 1/2 (most of the LOD), temporal near/far 1/8 each
        long[] share = {maxQuads / 4, maxQuads / 2, maxQuads / 8, maxQuads / 8};
        long base = 0;
        int largest = 0;
        for (int i = 0; i < BATCHES; i++) {
            this.batchBase[i] = (int) base;
            this.batchCap[i] = (int) share[i];
            base += share[i];
            largest = Math.max(largest, this.batchCap[i]);
        }
        this.maxChunks = (largest + CHUNK_QUADS - 1) / CHUNK_QUADS + 1;
        this.quadRefs = new GlBuffer(base * 8L).zero();
        this.superCmds = new GlBuffer((long) BATCHES * this.maxChunks * CMD_SIZE).zero();

        {//batchBase / batchCap (std430 offset 48 / 64), counters start at zero
            long ptr = UploadStream.INSTANCE.upload(this.state, 48, 32);
            for (int i = 0; i < BATCHES; i++) MemoryUtil.memPutInt(ptr + i * 4L, this.batchBase[i]);
            for (int i = 0; i < BATCHES; i++) MemoryUtil.memPutInt(ptr + 16 + i * 4L, this.batchCap[i]);
            UploadStream.INSTANCE.commit();
        }

        this.compactShader = Shader.make()
                .define("MAX_RUNS", MAX_RUNS)
                .define("FALLBACK_CAP", FALLBACK_CAP)
                .define("OPAQUE_MAX", OPAQUE_MAX)
                .define("TEMPORAL_MAX", TEMPORAL_MAX)
                .define("TEMPORAL_OFFSET", TEMPORAL_OFFSET)
                .add(ShaderType.COMPUTE, "voxy:lod/superbatch/compact.comp")
                .compile();
        this.expandShader = Shader.make()
                .define("MAX_RUNS", MAX_RUNS)
                .add(ShaderType.COMPUTE, "voxy:lod/superbatch/expand.comp")
                .compile();
        this.cmdsShader = Shader.make()
                .define("CHUNK_QUADS", CHUNK_QUADS)
                .define("MAX_CHUNKS", this.maxChunks)
                .define("FALLBACK_CAP", FALLBACK_CAP)
                .add(ShaderType.COMPUTE, "voxy:lod/superbatch/cmds.comp")
                .compile();

        this.legacyShader = this.terrain(false, false);
        this.nearShader = this.terrain(true, false);
        this.farShader = this.terrain(true, true);
        Logger.info("noviux: SuperBatch MDIC backend on (" + maxQuads + " quad refs, " + (base * 8L / (1024 * 1024)) + " MB, far split " + this.farSplit + ")");
    }

    private Shader terrain(boolean superBatch, boolean noBoundTest) {
        String vertex = ShaderLoader.parse("voxy:lod/gl46/quads3.vert");
        String taa = this.pipeline.taaFunction("taaShift");
        if (taa != null) {
            vertex += "\n" + taa;
        }
        return Shader.make()
                .defineIf("TAA_PATCH", taa != null)
                .defineIf("USE_REVERSE_Z", this.pipeline.isReverseZ())
                .defineIf("DARKENED_TINTING", Minecraft.getInstance().level.effects().constantAmbientLight())
                .defineIf("SUPERBATCH", superBatch)
                .defineIf("NO_BOUND_TEST", noBoundTest)
                .addSource(ShaderType.VERTEX, vertex)
                .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                .compile();
    }

    /** nearest-AABB-point distance beyond which no vanilla section can bound a LOD fragment, squared (0 = no far split) */
    private float farDistanceSq() {
        if (!this.farSplit) return 0f;
        double r = VoxyRenderSystem.getVanillaRenderDistance();
        double a = r + 17.0 * Math.sqrt(2.0), b = r + 17.0;
        return (float) (a * a + b * b);
    }

    @Override
    public void buildDrawCalls(MDICViewport viewport) {
        super.buildDrawCalls(viewport);//cmdgen, translucency, positions
        if (this.geometryManager.getSectionCount() == 0) return;

        nglClearNamedBufferSubData(this.state.id, GL_R32UI, 0, STATE_COUNTER_BYTES, GL_RED_INTEGER, GL_UNSIGNED_INT, 0);

        this.compactShader.bind();
        glUniform1f(0, this.farDistanceSq());
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.state.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.drawCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.drawCountCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, this.runs.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.indirectLookupBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, this.fallbackCmds.id);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT);
        glDispatchCompute(COMPACT_GROUPS, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);

        this.expandShader.bind();
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.state.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, this.runs.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, this.quadRefs.id);
        glDispatchCompute(EXPAND_GROUPS, 1, 1);

        this.cmdsShader.bind();
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.state.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.superCmds.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, this.superCounts.id);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);

        //once a second: tell the log when the capacities were too small (the fallback lists kept it correct)
        if (!this.warnedOverflow && (this.frame++ % 120) == 0) {
            DownloadStream.INSTANCE.download(this.state, 40, 4, down -> {
                if (MemoryUtil.memGetInt(down.address) != 0 && !this.warnedOverflow) {
                    this.warnedOverflow = true;
                    Logger.warn("noviux: SuperBatch capacity exceeded, the rest is drawn per section (raise -Dnoviux.supermdic.maxQuads)");
                }
            });
        }
    }

    private void draw(MDICViewport viewport, Shader shader, GlBuffer indirect, long indirectOffset, long countOffset, int maxDraws, boolean superBatch) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        shader.bind();
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindOpaque(viewport);
        this.bindRenderingBuffers(viewport);
        if (superBatch) {
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.quadRefs.id);
        }
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, indirect.id);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, this.superCounts.id);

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

    private void drawKind(MDICViewport viewport, int kind) {
        int near = kind * 2, far = kind * 2 + 1;
        this.draw(viewport, this.nearShader, this.superCmds, (long) near * this.maxChunks * CMD_SIZE, near * 4L, this.maxChunks, true);
        this.draw(viewport, this.farShader, this.superCmds, (long) far * this.maxChunks * CMD_SIZE, far * 4L, this.maxChunks, true);
        this.draw(viewport, this.legacyShader, this.fallbackCmds, (long) kind * FALLBACK_CAP * CMD_SIZE, 16 + kind * 4L,
                Math.min(FALLBACK_CAP, this.geometryManager.getSectionCount() * 7 + 128), false);
    }

    @Override
    public void renderOpaque(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.uploadUniformBuffer(viewport);
        this.drawKind(viewport, 0);
    }

    @Override
    public void renderTemporal(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.drawKind(viewport, 1);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: SuperBatch MDIC");
    }

    @Override
    public void free() {
        super.free();
        this.state.free();
        this.runs.free();
        this.quadRefs.free();
        this.superCmds.free();
        this.superCounts.free();
        this.fallbackCmds.free();
        this.compactShader.free();
        this.expandShader.free();
        this.cmdsShader.free();
        this.legacyShader.free();
        this.nearShader.free();
        this.farShader.free();
    }
}
