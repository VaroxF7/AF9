package me.cortex.voxy.client.core.rendering.util;

import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;

import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL14C.GL_TEXTURE_COMPARE_MODE;
import static org.lwjgl.opengl.GL15C.GL_READ_ONLY;
import static org.lwjgl.opengl.GL15C.GL_WRITE_ONLY;
import static org.lwjgl.opengl.GL20C.glUniform1i;
import static org.lwjgl.opengl.GL20C.glUniform2i;
import static org.lwjgl.opengl.GL30C.GL_R32F;
import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.glDispatchCompute;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.glTextureParameteri;

/**
 * Hi-Z depth pyramid built by compute (hiz/hiz.comp): GL_R32F, level 0 is the power of two at or below the screen size (each texel the conservative
 * reduction of the 1-2 screen pixels per axis it covers), every further level the 2x2 reduction of the one above, down to the largest dimension being 1.
 * Each dispatch writes 6 levels through 6 image units (NVIDIA exposes only 8), so up to 2048 pixels wide takes two dispatches and 4096 three, replacing the
 * 10-12 raster passes (each with an FBO rebind, a texture barrier and a memory barrier) of the old depth-format HiZBuffer.
 * Being R32F it also never samples lower mips of a depth-stencil texture, the reason Capabilities used to run its AMD depth sampler self test.
 * The texture layout seen by the traversal (screenspace.glsl) is unchanged: same level 0 size, same packed size, texelFetch per level.
 */
public class ComputeHiZBuffer {
    private static final int LEVELS_PER_PASS = 6;
    private static final int TILE = 32;//first level texels a workgroup reduces (16x16 invocations, 2x2 each)

    private Shader hiz;
    //Track B Reverse-Z: the other reduction (min <-> max), compiled on first use by setReverseZ
    private Shader hizOther;
    private boolean reverseZ;
    private final int sampler = glGenSamplers();
    private GlTexture texture;
    private int levels;
    private int width;
    private int height;

    public ComputeHiZBuffer() {
        this(false);
    }

    public ComputeHiZBuffer(boolean reverseZ) {
        this.reverseZ = reverseZ;
        this.hiz = compileShader(reverseZ);
        //texelFetch only, the sampler just keeps depth compare off and no filtering on the source depth
        glSamplerParameteri(this.sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_NEAREST);
        glSamplerParameteri(this.sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(this.sampler, GL_TEXTURE_COMPARE_MODE, GL_NONE);
        glSamplerParameteri(this.sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(this.sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    private static Shader compileShader(boolean reverseZ) {
        return Shader.make()
                .defineIf("USE_REVERSE_Z", reverseZ)
                .add(ShaderType.COMPUTE, "voxy:hiz/hiz.comp")
                .compile()
                .name(reverseZ ? "HiZ Builder (reverse Z)" : "HiZ Builder");
    }

    /** Track B Reverse-Z: min reduction (near = 1, far = 0) instead of max. Cheap when unchanged; the other shader is compiled once on first use. */
    public void setReverseZ(boolean reverseZ) {
        if (this.reverseZ == reverseZ) return;
        if (this.hizOther == null) {
            this.hizOther = compileShader(reverseZ);
        }
        Shader t = this.hiz;
        this.hiz = this.hizOther;
        this.hizOther = t;
        this.reverseZ = reverseZ;
    }

    private void alloc(int width, int height) {
        //log2 of the (power of two) largest dimension, the same level count the raster HiZBuffer had
        this.levels = Math.max(1, Integer.numberOfTrailingZeros(Math.max(width, height)));
        this.texture = new GlTexture().store(GL_R32F, this.levels, width, height).name("HiZ");
        glTextureParameteri(this.texture.id, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_NEAREST);
        glTextureParameteri(this.texture.id, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTextureParameteri(this.texture.id, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTextureParameteri(this.texture.id, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        this.width = width;
        this.height = height;
    }

    private static int levelSize(int base, int level) {
        return Math.max(1, base >> level);
    }

    public void buildMipChain(int srcDepthTex, int width, int height) {
        int pw = Integer.highestOneBit(Math.max(1, width));
        int ph = Integer.highestOneBit(Math.max(1, height));
        if (this.texture == null || this.width != pw || this.height != ph) {
            if (this.texture != null) {
                this.texture.free();
                this.texture = null;
            }
            this.alloc(pw, ph);
        }

        this.hiz.bind();
        glBindSampler(0, this.sampler);

        for (int first = 0; first < this.levels; first += LEVELS_PER_PASS) {
            int count = Math.min(LEVELS_PER_PASS, this.levels - first);
            int dw = levelSize(this.width, first);
            int dh = levelSize(this.height, first);
            if (first == 0) {
                glBindTextureUnit(0, srcDepthTex);
                glUniform2i(0, Math.max(1, width), Math.max(1, height));
                glUniform1i(1, 0);
                glUniform1i(4, 1);
            } else {
                glBindTextureUnit(0, this.texture.id);
                glUniform2i(0, levelSize(this.width, first - 1), levelSize(this.height, first - 1));
                glUniform1i(1, first - 1);
                glUniform1i(4, 0);
            }
            glUniform2i(2, dw, dh);
            glUniform1i(3, count);
            for (int i = 0; i < LEVELS_PER_PASS; i++) {
                //Unused units get the last real level, the shader never stores to them (levelCount)
                glBindImageTexture(i, this.texture.id, first + Math.min(i, count - 1), false, 0, GL_WRITE_ONLY, GL_R32F);
            }
            glDispatchCompute((dw + TILE - 1) / TILE, (dh + TILE - 1) / TILE, 1);
            //Image stores -> the next pass's texelFetch and the traversal's texelFetch
            glMemoryBarrier(GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
        }

        for (int i = 0; i < LEVELS_PER_PASS; i++) {
            glBindImageTexture(i, 0, 0, false, 0, GL_READ_ONLY, GL_R32F);
        }
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
    }

    public void free() {
        if (this.texture != null) {
            this.texture.free();
            this.texture = null;
        }
        glDeleteSamplers(this.sampler);
        this.hiz.free();
        if (this.hizOther != null) this.hizOther.free();
    }

    public int getHizTextureId() {
        return this.texture != null ? this.texture.id : 0;
    }

    public boolean isAllocated() {
        return this.texture != null && this.levels > 0;
    }

    public int getMaxLevel() {
        return Math.max(0, this.levels - 1);
    }

    /** level 0 size in pixels (width << 16 | height), as screenspace.glsl reads it */
    public int getPackedLevels() {
        return (this.width<<16)|this.height;
    }
}
