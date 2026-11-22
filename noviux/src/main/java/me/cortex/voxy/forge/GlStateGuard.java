package me.cortex.voxy.forge;

import org.lwjgl.opengl.ARBIndirectParameters;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL40C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryStack;

/**
 * Pooled, DSA-based OpenGL state barrier that saves and restores only the bindings touched by a pass
 * without issuing the 200+ glActiveTexture/redundant indexed queries of legacy state guards.
 */
public final class GlStateGuard {
    private static final int MAX_UNITS = 24;
    private static final int MAX_BASES = 16;
    private static final int MAX_IMAGES = 8;
    private static final int POOL_CAPACITY = 4;

    private static final GlStateGuard[] POOL = new GlStateGuard[POOL_CAPACITY];
    private static int poolSize;

    private boolean inUse;
    private int savedTexUnits;
    private int savedBufferBases;
    private int savedImageUnits;
    private boolean savedLodState;

    private boolean blend, depthTest, depthMask, cull, stencil, scissor, polyOffset;
    private int srcRgb, dstRgb, srcA, dstA, blendEqRgb, blendEqA, depthFunc, activeTex, drawFbo, readFbo, program, vao, frontFace, cullMode;
    private int stencilFunc, stencilRef, stencilMask, stencilWriteMask, sFail, sZFail, sZPass;
    private int provokingVertex;
    private final boolean[] colorMask = new boolean[4];
    private final int[] viewport = new int[4];

    private final int[] tex2d = new int[MAX_UNITS];
    private final int[] samplers = new int[MAX_UNITS];

    private int arrayBuf, elementBuf, unpackPbo, packPbo;
    private int unpackRowLen, unpackImageHeight, unpackSkipPixels, unpackSkipRows, unpackSkipImages, unpackAlign;
    private int drawIndirect, dispatchIndirect, paramBuffer, uboGeneral, ssboGeneral;
    private int clipOrigin, clipDepthMode;

    private final int[] uboBuf = new int[MAX_BASES], ssboBuf = new int[MAX_BASES];
    private final long[] uboStart = new long[MAX_BASES], uboSize = new long[MAX_BASES], ssboStart = new long[MAX_BASES], ssboSize = new long[MAX_BASES];

    private final int[] imgName = new int[MAX_IMAGES], imgLevel = new int[MAX_IMAGES], imgLayer = new int[MAX_IMAGES];
    private final int[] imgAccess = new int[MAX_IMAGES], imgFormat = new int[MAX_IMAGES];
    private final boolean[] imgLayered = new boolean[MAX_IMAGES];

    private GlStateGuard() {}

    private static GlStateGuard acquire() {
        GlStateGuard s;
        if (poolSize > 0) {
            int idx = --poolSize;
            s = POOL[idx];
            POOL[idx] = null;
        } else {
            s = new GlStateGuard();
        }
        s.inUse = true;
        return s;
    }

    public int drawFramebuffer() {
        return this.drawFbo;
    }

    /** Lightweight capture for cloud/post passes (8 texture units, 0 UBO/SSBO bases, 2 image units). */
    public static GlStateGuard capture() {
        return captureInternal(8, 0, 2, false);
    }

    /** Minimal capture for Iris beginLevelRendering (4 texture units, no buffer/image/PBO state). */
    public static GlStateGuard captureLight() {
        return captureInternal(4, 0, 0, false);
    }

    /** Full LOD pass capture: tracks indirect/clip/image/PBO state and clears GL_PIXEL_UNPACK_BUFFER before model uploads. */
    public static GlStateGuard captureForLod(boolean shaderPack) {
        return captureInternal(shaderPack ? MAX_UNITS : 8, shaderPack ? MAX_BASES : 10, MAX_IMAGES, true);
    }

    private static GlStateGuard captureInternal(int texUnits, int bufferBases, int imageUnits, boolean lodMode) {
        GlStateGuard s = acquire();
        s.savedTexUnits = Math.min(texUnits, MAX_UNITS);
        s.savedBufferBases = Math.min(bufferBases, MAX_BASES);
        s.savedImageUnits = Math.min(imageUnits, MAX_IMAGES);
        s.savedLodState = lodMode;

        s.blend = GL11C.glIsEnabled(GL11C.GL_BLEND);
        s.depthTest = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        s.cull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
        s.stencil = GL11C.glIsEnabled(GL11C.GL_STENCIL_TEST);
        s.scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        s.polyOffset = GL11C.glIsEnabled(GL11C.GL_POLYGON_OFFSET_FILL);
        s.depthMask = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);
        s.srcRgb = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB);
        s.dstRgb = GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB);
        s.srcA = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA);
        s.dstA = GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA);
        s.blendEqRgb = GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_RGB);
        s.blendEqA = GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_ALPHA);
        s.depthFunc = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
        s.frontFace = GL11C.glGetInteger(GL11C.GL_FRONT_FACE);
        s.cullMode = GL11C.glGetInteger(GL11C.GL_CULL_FACE_MODE);
        s.stencilFunc = GL11C.glGetInteger(GL11C.GL_STENCIL_FUNC);
        s.stencilRef = GL11C.glGetInteger(GL11C.GL_STENCIL_REF);
        s.stencilMask = GL11C.glGetInteger(GL11C.GL_STENCIL_VALUE_MASK);
        s.stencilWriteMask = GL11C.glGetInteger(GL11C.GL_STENCIL_WRITEMASK);
        s.sFail = GL11C.glGetInteger(GL11C.GL_STENCIL_FAIL);
        s.sZFail = GL11C.glGetInteger(GL11C.GL_STENCIL_PASS_DEPTH_FAIL);
        s.sZPass = GL11C.glGetInteger(GL11C.GL_STENCIL_PASS_DEPTH_PASS);
        s.provokingVertex = GL11C.glGetInteger(GL32C.GL_PROVOKING_VERTEX);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var b = stack.malloc(4);
            GL11C.glGetBooleanv(GL11C.GL_COLOR_WRITEMASK, b);
            for (int i = 0; i < 4; i++) s.colorMask[i] = b.get(i) != 0;
            var v = stack.mallocInt(4);
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, v);
            for (int i = 0; i < 4; i++) s.viewport[i] = v.get(i);
        }

        s.activeTex = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        for (int i = 0; i < s.savedTexUnits; i++) {
            s.tex2d[i] = GL30C.glGetIntegeri(GL11C.GL_TEXTURE_BINDING_2D, i);
            s.samplers[i] = GL30C.glGetIntegeri(GL33C.GL_SAMPLER_BINDING, i);
        }

        s.drawFbo = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        s.readFbo = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        s.program = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        s.vao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        s.arrayBuf = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        s.elementBuf = GL11C.glGetInteger(GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING);

        if (s.savedImageUnits > 0) {
            for (int i = 0; i < s.savedImageUnits; i++) {
                int name = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_NAME, i);
                s.imgName[i] = name;
                if (name != 0) {
                    s.imgLevel[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LEVEL, i);
                    s.imgLayered[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LAYERED, i) != 0;
                    s.imgLayer[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LAYER, i);
                    s.imgAccess[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_ACCESS, i);
                    s.imgFormat[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_FORMAT, i);
                }
            }
        }

        if (s.savedBufferBases > 0) {
            s.drawIndirect = GL11C.glGetInteger(GL40C.GL_DRAW_INDIRECT_BUFFER_BINDING);
            s.paramBuffer = GL11C.glGetInteger(ARBIndirectParameters.GL_PARAMETER_BUFFER_BINDING_ARB);
            s.uboGeneral = GL11C.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
            s.ssboGeneral = GL11C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
            for (int i = 0; i < s.savedBufferBases; i++) {
                int ub = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, i);
                s.uboBuf[i] = ub;
                if (ub != 0) {
                    s.uboStart[i] = GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, i);
                    s.uboSize[i] = GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, i);
                }
                int sb = GL30C.glGetIntegeri(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING, i);
                s.ssboBuf[i] = sb;
                if (sb != 0) {
                    s.ssboStart[i] = GL32C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_START, i);
                    s.ssboSize[i] = GL32C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_SIZE, i);
                }
            }
        }

        if (lodMode) {
            s.dispatchIndirect = GL11C.glGetInteger(GL43C.GL_DISPATCH_INDIRECT_BUFFER_BINDING);
            s.clipOrigin = GL11C.glGetInteger(GL45C.GL_CLIP_ORIGIN);
            s.clipDepthMode = GL11C.glGetInteger(GL45C.GL_CLIP_DEPTH_MODE);

            s.packPbo = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING);
            s.unpackPbo = GL11C.glGetInteger(GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING);
            s.unpackRowLen = GL11C.glGetInteger(GL11C.GL_UNPACK_ROW_LENGTH);
            s.unpackImageHeight = GL11C.glGetInteger(GL12C.GL_UNPACK_IMAGE_HEIGHT);
            s.unpackSkipPixels = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_PIXELS);
            s.unpackSkipRows = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_ROWS);
            s.unpackSkipImages = GL11C.glGetInteger(GL12C.GL_UNPACK_SKIP_IMAGES);
            s.unpackAlign = GL11C.glGetInteger(GL11C.GL_UNPACK_ALIGNMENT);
            // Ensure raw CPU pointer glTextureSubImage2D in ModelFactory.processUploads() cannot collide with a foreign PBO
            if (s.unpackPbo != 0) {
                GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
            }
        }

        return s;
    }

    public void restore() {
        if (!this.inUse) {
            return;
        }
        try {
            set(GL11C.GL_BLEND, this.blend);
            set(GL11C.GL_DEPTH_TEST, this.depthTest);
            set(GL11C.GL_CULL_FACE, this.cull);
            set(GL11C.GL_STENCIL_TEST, this.stencil);
            set(GL11C.GL_SCISSOR_TEST, this.scissor);
            set(GL11C.GL_POLYGON_OFFSET_FILL, this.polyOffset);
            GL11C.glDepthMask(this.depthMask);
            GL14C.glBlendFuncSeparate(this.srcRgb, this.dstRgb, this.srcA, this.dstA);
            GL20C.glBlendEquationSeparate(this.blendEqRgb, this.blendEqA);
            GL11C.glDepthFunc(this.depthFunc);
            GL11C.glFrontFace(this.frontFace);
            GL11C.glCullFace(this.cullMode);
            GL11C.glStencilFunc(this.stencilFunc, this.stencilRef, this.stencilMask);
            GL11C.glStencilMask(this.stencilWriteMask);
            GL11C.glStencilOp(this.sFail, this.sZFail, this.sZPass);
            GL32C.glProvokingVertex(this.provokingVertex);
            GL11C.glColorMask(this.colorMask[0], this.colorMask[1], this.colorMask[2], this.colorMask[3]);
            GL11C.glViewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);

            for (int i = 0; i < this.savedTexUnits; i++) {
                int t = this.tex2d[i];
                GL45C.glBindTextureUnit(i, t != 0 && GL11C.glIsTexture(t) ? t : 0);
                int samp = this.samplers[i];
                GL33C.glBindSampler(i, samp != 0 && GL33C.glIsSampler(samp) ? samp : 0);
            }
            GL13C.glActiveTexture(this.activeTex);

            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, this.drawFbo != 0 && GL30C.glIsFramebuffer(this.drawFbo) ? this.drawFbo : 0);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, this.readFbo != 0 && GL30C.glIsFramebuffer(this.readFbo) ? this.readFbo : 0);
            GL20C.glUseProgram(this.program != 0 && GL20C.glIsProgram(this.program) ? this.program : 0);
            GL30C.glBindVertexArray(this.vao != 0 && GL30C.glIsVertexArray(this.vao) ? this.vao : 0);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, buf(this.arrayBuf));
            GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, buf(this.elementBuf));

            for (int i = 0; i < this.savedImageUnits; i++) {
                int name = this.imgName[i];
                if (name != 0 && GL11C.glIsTexture(name)) {
                    GL42C.glBindImageTexture(i, name, this.imgLevel[i], this.imgLayered[i], this.imgLayer[i], this.imgAccess[i], this.imgFormat[i]);
                } else {
                    GL42C.glBindImageTexture(i, 0, 0, false, 0, GL15C.GL_READ_ONLY, GL11C.GL_RGBA8);
                }
            }

            if (this.savedBufferBases > 0) {
                GL15C.glBindBuffer(GL40C.GL_DRAW_INDIRECT_BUFFER, buf(this.drawIndirect));
                GL15C.glBindBuffer(ARBIndirectParameters.GL_PARAMETER_BUFFER_ARB, buf(this.paramBuffer));
                for (int i = 0; i < this.savedBufferBases; i++) {
                    int ub = buf(this.uboBuf[i]);
                    if (ub != 0 && this.uboSize[i] > 0) GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, i, ub, this.uboStart[i], this.uboSize[i]);
                    else GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, i, ub);

                    int sb = buf(this.ssboBuf[i]);
                    if (sb != 0 && this.ssboSize[i] > 0) GL30C.glBindBufferRange(GL43C.GL_SHADER_STORAGE_BUFFER, i, sb, this.ssboStart[i], this.ssboSize[i]);
                    else GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, i, sb);
                }
                GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, buf(this.uboGeneral));
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, buf(this.ssboGeneral));
            }

            if (this.savedLodState) {
                GL15C.glBindBuffer(GL43C.GL_DISPATCH_INDIRECT_BUFFER, buf(this.dispatchIndirect));
                GL45C.glClipControl(this.clipOrigin, this.clipDepthMode);
                GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, this.unpackRowLen);
                GL11C.glPixelStorei(GL12C.GL_UNPACK_IMAGE_HEIGHT, this.unpackImageHeight);
                GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_PIXELS, this.unpackSkipPixels);
                GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_ROWS, this.unpackSkipRows);
                GL11C.glPixelStorei(GL12C.GL_UNPACK_SKIP_IMAGES, this.unpackSkipImages);
                GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, this.unpackAlign);
                GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, buf(this.unpackPbo));
                GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, buf(this.packPbo));
            }
        } finally {
            this.inUse = false;
            if (poolSize < POOL_CAPACITY) {
                POOL[poolSize++] = this;
            }
        }
    }

    /** A saved buffer name may have been deleted meanwhile (rebinding a deleted name is an error): bind 0 in that case. */
    private static int buf(int name) {
        return name != 0 && GL15C.glIsBuffer(name) ? name : 0;
    }

    private static void set(int cap, boolean on) {
        if (on) GL11C.glEnable(cap); else GL11C.glDisable(cap);
    }
}
