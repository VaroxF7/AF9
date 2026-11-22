package me.cortex.voxy.client.core.rendering.section.backend.visbuf;

import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL11C.GL_RGBA8;
import static org.lwjgl.opengl.GL15C.GL_READ_ONLY;
import static org.lwjgl.opengl.GL15C.GL_WRITE_ONLY;
import static org.lwjgl.opengl.GL20C.glUniform2i;
import static org.lwjgl.opengl.GL20C.nglUniformMatrix4fv;
import static org.lwjgl.opengl.GL33C.glBindSampler;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.glDispatchCompute;
import static org.lwjgl.opengl.GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;

/**
 * Phase 3 Single-Pass Fused Material + Inline SSAO Resolve ({@code visbuf/resolve.comp}, 8x8 groups, 1 image unit).
 * Runs once per frame after both opaque and temporal visibility passes + vanilla mask reset:
 * reconstructs exact ray-plane UVs &amp; analytical derivatives, shades with LightmapLutUbo, computes SSAO inline
 * using bit 31 (hasAO) of the visibility buffer, and writes directly to {@code colourSSAOTex} (eliminating ssaoCompute).
 */
public class FusedResolvePass {
    private final Shader shader;

    public FusedResolvePass(boolean darkenedTinting, boolean reverseZ) {
        this.shader = Shader.make()
                .defineIf("DARKENED_TINTING", darkenedTinting)
                .defineIf("USE_REVERSE_Z", reverseZ)
                .add(ShaderType.COMPUTE, "voxy:lod/visbuf/resolve.comp")
                .compile();
    }

    /**
     * Expects UBO 0 (SceneUniform), UBO 1 (LightmapLutUbo), SSBO 1 (quads), SSBO 2 (prevPositionBuffer),
     * SSBO 3 (models), SSBO 4 (colours), SSBO 5 (positionBuffer), and texture unit 0 (blockModelAtlas) to be bound.
     */
    public void resolveWithSsao(
            int visTex,
            int depthTex,
            int colourSsaoTex,
            int width,
            int height,
            Matrix4f sceneMvp,
            Matrix4f ssaoMvp
    ) {
        this.shader.bind();
        try (var stack = MemoryStack.stackPush()) {
            long ptr = stack.nmalloc(16 * 4);
            sceneMvp.invert(new Matrix4f()).getToAddress(ptr);
            nglUniformMatrix4fv(0, 1, false, ptr);
            ssaoMvp.getToAddress(ptr);
            nglUniformMatrix4fv(2, 1, false, ptr);
            ssaoMvp.invert(new Matrix4f()).getToAddress(ptr);
            nglUniformMatrix4fv(3, 1, false, ptr);
        }
        glUniform2i(1, width, height);
        glBindTextureUnit(1, depthTex);
        glBindSampler(1, 0);
        glBindTextureUnit(2, visTex);
        glBindSampler(2, 0);
        glBindImageTexture(0, colourSsaoTex, 0, false, 0, GL_WRITE_ONLY, GL_RGBA8);

        glMemoryBarrier(GL_FRAMEBUFFER_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        glDispatchCompute((width + 7) / 8, (height + 7) / 8, 1);
        // Translucent LOD blends into colourSSAOTex as framebuffer attachment and finish() samples it
        glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_FRAMEBUFFER_BARRIER_BIT);

        glBindImageTexture(0, 0, 0, false, 0, GL_READ_ONLY, GL_RGBA8);
        glBindTextureUnit(1, 0);
        glBindTextureUnit(2, 0);
    }

    public void free() {
        this.shader.free();
    }
}
