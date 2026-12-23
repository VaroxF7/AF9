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
import net.minecraft.client.Minecraft;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL20C.glUniform2f;
import static org.lwjgl.opengl.GL30C.glUniform1ui;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.GL_R32UI;
import static org.lwjgl.opengl.GL30C.GL_RED_INTEGER;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL42.glMemoryBarrier;
import static org.lwjgl.opengl.GL43.*;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.nglClearNamedBufferSubData;

/**
 * The LOD's opaque and temporal draws through mesh shaders instead of {@link MDICSectionRenderer}'s MDIC + quads3.vert, no-shader pipeline only:
 * <ol>
 *     <li>{@code meshamd/worklist.comp} turns cmdgen's per-bucket draw commands into work items of a few consecutive quads;</li>
 *     <li>a one-invocation pass of the maker's backend writes the mesh dispatch for that count;</li>
 *     <li>the maker's mesh shader (one workgroup per item) decodes each quad once, culls it (frustum sides, backface for single-sided buckets), drops the ones no pixel can see if asked to, packs the survivors
 *     and emits 4 vertices / 2 triangles each with per-primitive flat attributes; the fragment stage is quads.frag.</li>
 * </ol>
 * One draw per pass replaces tens of thousands. Translucent geometry keeps the legacy sorted MDIC path.
 */
public abstract class MeshBackend extends MDICSectionRenderer {
    /** Work item capacity: items <= visible quads / quads per item + draw commands (one partial item per command). */
    protected static final int OPAQUE_MAX_WORK = 1 << 21;
    private static final int TEMPORAL_MAX_WORK = 1 << 19;
    private static final int OPAQUE_MAX_DRAWS = 400_000;
    private static final int TEMPORAL_MAX_DRAWS = 100_000;

    /**
     * {@code -Dnoviux.mesh.smallQuadCull=true}: also drop quads that touch no pixel centre (shaders/lod/small_quad_cull.glsl). The picture is the same with
     * and without it; off until a measurement on a real card shows that it is faster.
     */
    private static final boolean SMALL_QUAD_CULL = Boolean.getBoolean("noviux.mesh.smallQuadCull");

    private final Shader worklistShader;
    private final Shader dispatchShader;
    private final Shader meshShader;
    private final GlBuffer opaqueWork = new GlBuffer(16L + (long) OPAQUE_MAX_WORK * 16).zero();
    private final GlBuffer temporalWork = new GlBuffer(16L + (long) TEMPORAL_MAX_WORK * 16).zero();

    /**
     * @param dispatchShader see step 2; it finds the work buffer at SSBO 0 and the capacity in uniform 2
     * @param meshShader     the maker's mesh shader with quads.frag
     */
    protected MeshBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData, int quadsPerItem, Shader dispatchShader, Shader meshShader) {
        super(pipeline, modelStore, geometryData);
        this.worklistShader = Shader.make()
                .define("QUADS_PER_ITEM", quadsPerItem)
                .add(ShaderType.COMPUTE, "voxy:lod/meshamd/worklist.comp").compile();
        this.dispatchShader = dispatchShader;
        this.meshShader = meshShader;
    }

    protected static Shader meshShader(AbstractRenderPipeline pipeline, String define, String path) {
        //GL_EXT_mesh_shader reuses the NV token values for the stage enums (GL_MESH_SHADER_EXT == GL_MESH_SHADER_NV == 0x9559)
        return Shader.make()
                .define(define)
                .defineIf("CULL_NO_PIXEL", SMALL_QUAD_CULL)
                .defineIf("USE_REVERSE_Z", pipeline.isReverseZ())
                .defineIf("DARKENED_TINTING", Minecraft.getInstance().level.effects().constantAmbientLight())
                .addSource(ShaderType.MESH, ShaderLoader.parse(path))
                .addSource(ShaderType.FRAGMENT, ShaderLoader.parse("voxy:lod/gl46/quads.frag"))
                .compile();
    }

    /** binds what {@code dispatchShader} needs besides the work buffer */
    protected void bindDispatch() {}

    /** the draw call, with the work buffer at SSBO 0 and everything else of the pass bound */
    protected abstract void draw(GlBuffer work);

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
        this.bindDispatch();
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
        if (SMALL_QUAD_CULL) glUniform2f(0, viewport.width, viewport.height);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        this.draw(work);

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
    public void free() {
        super.free();
        this.worklistShader.free();
        this.dispatchShader.free();
        this.meshShader.free();
        this.opaqueWork.free();
        this.temporalWork.free();
    }
}
