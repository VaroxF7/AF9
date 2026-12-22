package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.JNI;

import java.util.List;

import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;

/**
 * AMD RDNA mesh shader backend (needs GL_EXT_mesh_shader), see {@link MeshBackend}. No task shader (AMD's task payload ring is overhead when nothing is amplified).
 * LWJGL 3.3.1 has no GL_EXT_mesh_shader bindings, so the draw goes through the driver's function pointer.
 */
public final class MeshAmdBackend extends MeshBackend {
    /**
     * Mesh workgroup layout. {@code wave64} ({@code -Dnoviux.meshamd.layout=wave64}): 64 lanes, 64 quads, each lane outputs its quad's 4 vertices / 2 triangles.
     * {@code perlane} (default, faster on the RX 9070 XT): 128 lanes, 32 quads, each lane exports exactly one vertex and at most one
     * triangle (AMD's mesh shader guidance), the quads decoded once into shared memory.
     */
    private static final boolean PER_LANE = "perlane".equalsIgnoreCase(System.getProperty("noviux.meshamd.layout", "perlane").trim());

    private final long drawMeshTasksIndirect = drawFunction();

    /** the driver's glDrawMeshTasksIndirectEXT, 0 without the extension */
    public static long drawFunction() {
        try {
            return GL.getFunctionProvider().getFunctionAddress("glDrawMeshTasksIndirectEXT");
        } catch (Throwable t) {
            return 0;
        }
    }

    public MeshAmdBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData, PER_LANE ? 32 : 64,
                Shader.make().add(ShaderType.COMPUTE, "voxy:lod/meshamd/dispatch.comp").compile(),
                meshShader(pipeline, "MESH_AMD", PER_LANE ? "voxy:lod/meshamd/quads128.mesh" : "voxy:lod/meshamd/quads.mesh"));
        Logger.info("noviux: AMD mesh shader backend on (GL_EXT_mesh_shader, layout " + (PER_LANE ? "perlane: 128 lanes / 32 quads" : "wave64: 64 lanes / 64 quads") + ", per-quad frustum + backface culling)");
    }

    @Override
    protected void draw(GlBuffer work) {
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, work.id);
        //glDrawMeshTasksIndirectEXT(GLintptr indirect): the (x, y, z) dispatch sits at byte 4 of the work buffer
        JNI.callPV(4L, this.drawMeshTasksIndirect);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: AMD mesh shaders (EXT)");
    }
}
