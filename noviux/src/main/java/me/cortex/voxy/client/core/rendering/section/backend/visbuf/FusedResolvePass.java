package me.cortex.voxy.client.core.rendering.section.backend.visbuf;

import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL11C.GL_RGBA8;
import static org.lwjgl.opengl.GL15C.GL_READ_ONLY;
import static org.lwjgl.opengl.GL15C.GL_WRITE_ONLY;
import static org.lwjgl.opengl.GL20C.nglUniformMatrix4fv;
import static org.lwjgl.opengl.GL20C.glUniform2i;
import static org.lwjgl.opengl.GL33C.glBindSampler;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.glDispatchCompute;
import static org.lwjgl.opengl.GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;

/**
 * Track B: the resolve of {@link DirectVisBufferBackend} (shaders/lod/visbuf/resolve.comp, 8x8 groups, 1 image unit). For every pixel with a LOD
 * quad in the visibility buffer it rebuilds the quad, gets the uv from a ray/plane intersection and its derivatives analytically from the
 * neighbouring pixel rays (textureGrad), and writes the colour + metadata alpha the quad fragment shader would have written into the
 * pipeline's colour texture. Every visible pixel is shaded exactly once.
 * <p>
 * TODO (not fused yet, see TRACK-B-REPORT §7): SSAO, environmental fog, world edge fade, LOD-AA and saturation still run as their own passes
 * after this one; fusing them needs NormalRenderPipeline's post parameters moved into a shared uniform block.
 */
public class FusedResolvePass {
    private final Shader shader;

    public FusedResolvePass(boolean darkenedTinting) {
        this.shader = Shader.make()
                .defineIf("DARKENED_TINTING", darkenedTinting)
                .add(ShaderType.COMPUTE, "voxy:lod/visbuf/resolve.comp")
                .compile();
    }

    /**
     * Expects the section rendering buffers (scene UBO 0, quad / model / colour / position SSBOs, atlas unit 0, lightmap unit 1) to be bound.
     * @param sceneMvp the matrix written into the scene uniform (MVP translated by -innerTranslation)
     */
    public void resolve(int visTex, int colourTex, int width, int height, Matrix4f sceneMvp) {
        this.shader.bind();
        try (var stack = MemoryStack.stackPush()) {
            long ptr = stack.nmalloc(16 * 4);
            sceneMvp.invert(new Matrix4f()).getToAddress(ptr);
            nglUniformMatrix4fv(0, 1, false, ptr);
        }
        glUniform2i(1, width, height);
        glBindTextureUnit(2, visTex);
        glBindSampler(2, 0);
        glBindImageTexture(0, colourTex, 0, false, 0, GL_WRITE_ONLY, GL_RGBA8);
        //the visibility buffer was written as a framebuffer attachment
        glMemoryBarrier(GL_FRAMEBUFFER_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
        glDispatchCompute((width + 7) / 8, (height + 7) / 8, 1);
        //SSAO samples the colour texture, the translucent pass and the final blit read it too
        glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_FRAMEBUFFER_BARRIER_BIT);
        glBindImageTexture(0, 0, 0, false, 0, GL_READ_ONLY, GL_RGBA8);
        glBindTextureUnit(2, 0);
    }

    public void free() {
        this.shader.free();
    }
}
