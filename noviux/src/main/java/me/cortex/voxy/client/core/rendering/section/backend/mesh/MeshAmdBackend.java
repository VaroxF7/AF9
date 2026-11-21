package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.gl.GlBuffer;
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
import org.lwjgl.opengl.GL;
import org.lwjgl.system.JNI;

import java.util.List;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL30C.glUniform1ui;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.GL_R32UI;
import static org.lwjgl.opengl.GL30C.GL_RED_INTEGER;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42.glMemoryBarrier;
import static org.lwjgl.opengl.GL43.*;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.nglClearNamedBufferSubData;

/**
 * Track B: AMD RDNA mesh shader backend ({@code -Dnoviux.backend=meshamd}, no-shader pipeline only, needs GL_EXT_mesh_shader; the default stays
 * {@link MDICSectionRenderer}). The opaque and temporal LOD draws go through {@code GL_EXT_mesh_shader} instead of MDIC + quads3.vert:
 * <ol>
 *     <li>{@code meshamd/worklist.comp} turns cmdgen's per-bucket draw commands into work items of up to 64 consecutive quads;</li>
 *     <li>{@code meshamd/dispatch.comp} writes the mesh dispatch for that count;</li>
 *     <li>{@code meshamd/quads.mesh} (one Wave64 workgroup per item, one quad per lane) decodes each quad once, culls it (frustum sides,
 *     backface for single-sided buckets), packs the survivors and emits 4 vertices / 2 triangles each with per-primitive flat attributes;
 *     the fragment stage is quads.frag ({@code MESH_AMD}).</li>
 * </ol>
 * One {@code glDrawMeshTasksIndirectEXT} per pass replaces tens of thousands of MDIC draws. No task shader (AMD's task payload ring is overhead
 * when nothing is amplified). LWJGL 3.3.1 has no GL_EXT_mesh_shader bindings, so the draw goes through the driver's function pointer.
 * Translucent geometry keeps the legacy sorted MDIC path.
 */
public class MeshAmdBackend extends MDICSectionRenderer {
    //Work item capacity: items <= visible quads/64 + draw commands (one partial item per command). 2M items cover ~100M visible quads.
    private static final int OPAQUE_MAX_WORK = 1 << 21;
    private static final int TEMPORAL_MAX_WORK = 1 << 19;
    private static final int OPAQUE_MAX_DRAWS = 400_000;
    private static final int TEMPORAL_MAX_DRAWS = 100_000;

    /**
     * Mesh workgroup layout. {@code wave64} ({@code -Dnoviux.meshamd.layout=wave64}): 64 lanes, 64 quads, each lane outputs its quad's 4 vertices / 2 triangles.
     * {@code perlane} (default, faster on the RX 9070 XT): 128 lanes, 32 quads, each lane exports exactly one vertex and at most one
     * triangle (AMD's mesh shader guidance), the quads decoded once into shared memory.
     */
    private static final boolean PER_LANE = "perlane".equalsIgnoreCase(System.getProperty("noviux.meshamd.layout", "perlane").trim());

    private final long drawMeshTasksIndirect;
    private final Shader worklistShader;
    private final Shader dispatchShader;
    private final Shader meshShader;
    private final GlBuffer opaqueWork = new GlBuffer(16L + (long) OPAQUE_MAX_WORK * 16).zero();
    private final GlBuffer temporalWork = new GlBuffer(16L + (long) TEMPORAL_MAX_WORK * 16).zero();

    public static long drawFunction() {
        try {
            return GL.getFunctionProvider().getFunctionAddress("glDrawMeshTasksIndirectEXT");
        } catch (Throwable t) {
            return 0;
        }
    }

    public MeshAmdBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
        this.drawMeshTasksIndirect = drawFunction();
        if (this.drawMeshTasksIndirect == 0) {
            throw new IllegalStateException("glDrawMeshTasksIndirectEXT not exported by the driver");
        }
        this.worklistShader = Shader.make()
                .define("QUADS_PER_ITEM", PER_LANE ? 32 : 64)
                .add(ShaderType.COMPUTE, "voxy:lod/meshamd/worklist.comp").compile();
        this.dispatchShader = Shader.make().add(ShaderType.COMPUTE, "voxy:lod/meshamd/dispatch.comp").compile();
        //GL_EXT_mesh_shader reuses the NV token values for the stage enums (GL_MESH_SHADER_EXT == GL_MESH_SHADER_NV == 0x9559)
        this.meshShader = Shader.make()
                .define("MESH_AMD")
                .defineIf("USE_REVERSE_Z", pipeline.isReverseZ())
                .defineIf("DARKENED_TINTING", Minecraft.getInstance().level.effects().constantAmbientLight())
                .addSource(ShaderType.MESH, ShaderLoader.parse(PER_LANE ? "voxy:lod/meshamd/quads128.mesh" : "voxy:lod/meshamd/quads.mesh"))
                .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                .compile();
        Logger.info("noviux: AMD mesh shader backend on (GL_EXT_mesh_shader, layout " + (PER_LANE ? "perlane: 128 lanes / 32 quads" : "wave64: 64 lanes / 64 quads") + ", per-quad frustum + backface culling)");
    }

    private void buildWork(MDICViewport viewport, GlBuffer work, int firstCommand, boolean temporal, int maxDraws, int maxWork) {
        nglClearNamedBufferSubData(work.id, GL_R32UI, 0, 16, GL_RED_INTEGER, GL_UNSIGNED_INT, 0);
        this.worklistShader.bind();
        glUniform1ui(0, firstCommand);
        glUniform1ui(1, temporal ? 1 : 0);
        glUniform1ui(2, maxWork);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, work.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.drawCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.drawCountCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.indirectLookupBuffer.id);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT);
        glDispatchCompute((maxDraws + 63) / 64, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);

        this.dispatchShader.bind();
        glUniform1ui(2, maxWork);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);
    }

    private void drawWork(MDICViewport viewport, GlBuffer work) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        this.meshShader.bind();
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindOpaque(viewport);
        this.bindRenderingBuffers(viewport);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, work.id);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, work.id);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        //glDrawMeshTasksIndirectEXT(GLintptr indirect): the (x, y, z) dispatch sits at byte 4 of the work buffer
        JNI.callPV(4L, this.drawMeshTasksIndirect);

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
        //last frame's commands, drawn before buildDrawCalls rewrites them (and positionBuffer) for this frame, like the legacy path
        this.buildWork(viewport, this.opaqueWork, 0, false, Math.min((int) (this.geometryManager.getSectionCount() * 4.4 + 128), OPAQUE_MAX_DRAWS), OPAQUE_MAX_WORK);
        this.drawWork(viewport, this.opaqueWork);
    }

    @Override
    public void renderTemporal(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.buildWork(viewport, this.temporalWork, TEMPORAL_OFFSET, true, Math.min(this.geometryManager.getSectionCount(), TEMPORAL_MAX_DRAWS), TEMPORAL_MAX_WORK);
        this.drawWork(viewport, this.temporalWork);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: AMD mesh shaders (EXT)");
    }

    @Override
    public void free() {
        super.free();
        this.worklistShader.free();
        this.dispatchShader.free();
        this.meshShader.free();
        this.opaqueWork.free();
        this.temporalWork.free();
    }
}
