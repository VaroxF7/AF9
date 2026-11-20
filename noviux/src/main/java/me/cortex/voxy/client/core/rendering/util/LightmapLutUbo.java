package me.cortex.voxy.client.core.rendering.util;

import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;

import static org.lwjgl.opengl.GL30C.glBindBufferBase;
import static org.lwjgl.opengl.GL31C.GL_UNIFORM_BUFFER;
import static org.lwjgl.opengl.GL42C.GL_UNIFORM_BARRIER_BIT;
import static org.lwjgl.opengl.GL42C.glMemoryBarrier;
import static org.lwjgl.opengl.GL43C.GL_SHADER_STORAGE_BUFFER;
import static org.lwjgl.opengl.GL43C.glDispatchCompute;

/**
 * Computes a 256-entry vec4 lightmap lookup table (4 KB) from Minecraft's lightmap texture once per frame
 * so vertex/mesh shaders index a uniform buffer instead of performing per-vertex texture fetches.
 */
public class LightmapLutUbo {
    public static final int SIZE_BYTES = 256 * 16;

    private final GlBuffer ubo = new GlBuffer(SIZE_BYTES).name("LightmapLutUbo");
    private final Shader compute = Shader.make()
            .add(ShaderType.COMPUTE, "voxy:util/lightmap_lut.comp")
            .compile();

    public void update() {
        this.compute.bind();
        LightMapHelper.bind(0);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.ubo.id);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_UNIFORM_BARRIER_BIT);
    }

    public void bindUbo(int binding) {
        glBindBufferBase(GL_UNIFORM_BUFFER, binding, this.ubo.id);
    }

    public int id() {
        return this.ubo.id;
    }

    public void free() {
        this.compute.free();
        this.ubo.free();
    }
}
