package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.common.Logger;

import java.util.List;

import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL43.GL_SHADER_STORAGE_BUFFER;
import static org.lwjgl.opengl.NVMeshShader.glMultiDrawMeshTasksIndirectNV;

/**
 * Nvidia mesh shader backend (GL_NV_mesh_shader: GTX 16 and RTX cards), see {@link MeshBackend}: meshlets of 16 quads, 64 vertices and 32 triangles, the size those cards
 * are built for. Written and compiled without such a card at hand, so it is only used when it is asked for ({@code LOD renderer} setting or {@code -Dnoviux.backend=meshnv}).
 */
public final class MeshNvBackend extends MeshBackend {
    private static final int QUADS = 16;
    /** a draw may have 65535 mesh workgroups at least; meshnv/dispatch.comp gives each 32768 */
    private static final int DRAWS = OPAQUE_MAX_WORK / 32768;

    private final GlBuffer draws = new GlBuffer(DRAWS * 8L).zero();

    public MeshNvBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData, QUADS,
                Shader.make().define("MESH_DRAWS", DRAWS).add(ShaderType.COMPUTE, "voxy:lod/meshnv/dispatch.comp").compile(),
                meshShader(pipeline, "MESH_NV", "voxy:lod/meshnv/quads.mesh"));
        Logger.info("noviux: Nvidia mesh shader backend on (GL_NV_mesh_shader, " + QUADS + " quads per meshlet, per-quad frustum + backface culling)");
    }

    @Override
    protected void bindDispatch() {
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.draws.id);
    }

    @Override
    protected void draw(GlBuffer work) {
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, this.draws.id);
        glMultiDrawMeshTasksIndirectNV(0L, DRAWS, 8);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: Nvidia mesh shaders (NV)");
    }

    @Override
    public void free() {
        super.free();
        this.draws.free();
    }
}
