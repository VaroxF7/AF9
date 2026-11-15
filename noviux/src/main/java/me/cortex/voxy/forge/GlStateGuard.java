package me.cortex.voxy.forge;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL45C;

/** Saves the raw OpenGL state the LOD draw touches and puts it back, so the game's cached GlStateManager state stays truthful (the hotbar and GUI sprites vanished under shader packs without this). */
public final class GlStateGuard {
    /** texture units saved and restored: vanilla tracks 12, but shader pack programs (Iris/Neovis, colortex up to 31 plus pack samplers) and the patched LOD shaders (pack samplers from unit 6 up) use more */
    private static final int UNITS = 32;

    private boolean blend, depthTest, depthMask, cull, stencil, scissor, polyOffset, cullFaceBackIsDefault;
    private int srcRgb, dstRgb, srcA, dstA, blendEqRgb, blendEqA, depthFunc, activeTex, drawFbo, readFbo, program, vao, frontFace, cullMode;
    private int stencilFunc, stencilRef, stencilMask, stencilWriteMask, sFail, sZFail, sZPass;
    /** Voxy's terrain draw switches to the first vertex convention and never switches back (vanilla, Embeddium and shader packs expect the default, last) */
    private int provokingVertex;
    private final boolean[] colorMask = new boolean[4];
    private final int[] viewport = new int[4];
    private final int[] tex2d = new int[UNITS];
    private final int[] samplers = new int[UNITS];
    private int arrayBuf, elementBuf, unpackPbo, packPbo;
    private int drawIndirect, paramBuffer, uboGeneral, ssboGeneral;
    private static final int BASES = 16;
    private final int[] uboBuf = new int[BASES], ssboBuf = new int[BASES];
    private final long[] uboStart = new long[BASES], uboSize = new long[BASES], ssboStart = new long[BASES], ssboSize = new long[BASES];

    public int drawFramebuffer() {
        return this.drawFbo;
    }

    public static GlStateGuard capture() {
        var s = new GlStateGuard();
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
        s.provokingVertex = GL11C.glGetInteger(org.lwjgl.opengl.GL32C.GL_PROVOKING_VERTEX);
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var b = stack.malloc(4);
            GL11C.glGetBooleanv(GL11C.GL_COLOR_WRITEMASK, b);
            for (int i = 0; i < 4; i++) s.colorMask[i] = b.get(i) != 0;
            var v = stack.mallocInt(4);
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, v);
            for (int i = 0; i < 4; i++) s.viewport[i] = v.get(i);
        }
        s.activeTex = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        for (int i = 0; i < UNITS; i++) {
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + i);
            s.tex2d[i] = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
            s.samplers[i] = GL11C.glGetInteger(GL33C.GL_SAMPLER_BINDING);
        }
        GL13C.glActiveTexture(s.activeTex);
        s.drawFbo = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        s.readFbo = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        s.program = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        s.vao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        s.arrayBuf = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        s.elementBuf = GL11C.glGetInteger(GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        s.unpackPbo = GL11C.glGetInteger(GL21Pbo.UNPACK);
        s.packPbo = GL11C.glGetInteger(GL21Pbo.PACK);
        //Voxy rebinds uniform/storage buffer base bindings and the indirect buffers; Embeddium/Oculus draw hundreds of regions after us and expect theirs
        s.drawIndirect = GL11C.glGetInteger(0x8F43);//GL_DRAW_INDIRECT_BUFFER_BINDING
        s.paramBuffer = GL11C.glGetInteger(0x80EF);//GL_PARAMETER_BUFFER_BINDING_ARB
        s.uboGeneral = GL11C.glGetInteger(0x8A28);//GL_UNIFORM_BUFFER_BINDING
        s.ssboGeneral = GL11C.glGetInteger(0x90D3);//GL_SHADER_STORAGE_BUFFER_BINDING
        for (int i = 0; i < BASES; i++) {
            s.uboBuf[i] = GL30C.glGetIntegeri(0x8A28, i);
            s.uboStart[i] = org.lwjgl.opengl.GL32C.glGetInteger64i(0x8A29, i);//GL_UNIFORM_BUFFER_START
            s.uboSize[i] = org.lwjgl.opengl.GL32C.glGetInteger64i(0x8A2A, i);//GL_UNIFORM_BUFFER_SIZE
            s.ssboBuf[i] = GL30C.glGetIntegeri(0x90D3, i);
            s.ssboStart[i] = org.lwjgl.opengl.GL32C.glGetInteger64i(0x90D4, i);//GL_SHADER_STORAGE_BUFFER_START
            s.ssboSize[i] = org.lwjgl.opengl.GL32C.glGetInteger64i(0x90D5, i);//GL_SHADER_STORAGE_BUFFER_SIZE
        }
        return s;
    }

    private static final class GL21Pbo {
        static final int PACK = 0x88ED, UNPACK = 0x88EF;//GL_PIXEL_PACK/UNPACK_BUFFER_BINDING
    }

    public void restore() {
        set(GL11C.GL_BLEND, blend);
        set(GL11C.GL_DEPTH_TEST, depthTest);
        set(GL11C.GL_CULL_FACE, cull);
        set(GL11C.GL_STENCIL_TEST, stencil);
        set(GL11C.GL_SCISSOR_TEST, scissor);
        set(GL11C.GL_POLYGON_OFFSET_FILL, polyOffset);
        GL11C.glDepthMask(depthMask);
        GL14C.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
        GL20C.glBlendEquationSeparate(blendEqRgb, blendEqA);
        GL11C.glDepthFunc(depthFunc);
        GL11C.glFrontFace(frontFace);
        GL11C.glCullFace(cullMode);
        GL11C.glStencilFunc(stencilFunc, stencilRef, stencilMask);
        GL11C.glStencilMask(stencilWriteMask);
        GL11C.glStencilOp(sFail, sZFail, sZPass);
        org.lwjgl.opengl.GL32C.glProvokingVertex(provokingVertex);
        GL11C.glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
        GL11C.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        for (int i = 0; i < UNITS; i++) {
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + i);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, tex2d[i]);
            GL33C.glBindSampler(i, samplers[i]);
        }
        GL13C.glActiveTexture(activeTex);
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.glIsFramebuffer(drawFbo) ? drawFbo : 0);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, GL30C.glIsFramebuffer(readFbo) ? readFbo : 0);
        GL20C.glUseProgram(GL20C.glIsProgram(program) ? program : 0);
        GL30C.glBindVertexArray(GL30C.glIsVertexArray(vao) ? vao : 0);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, buf(arrayBuf));
        GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, buf(elementBuf));
        GL15C.glBindBuffer(0x88EC, buf(unpackPbo));//GL_PIXEL_UNPACK_BUFFER (0x88EF is only the binding query enum)
        GL15C.glBindBuffer(0x88EB, buf(packPbo));//GL_PIXEL_PACK_BUFFER
        GL15C.glBindBuffer(0x8F3F, buf(drawIndirect));//GL_DRAW_INDIRECT_BUFFER
        GL15C.glBindBuffer(0x80EE, buf(paramBuffer));//GL_PARAMETER_BUFFER_ARB
        for (int i = 0; i < BASES; i++) {
            if (uboBuf[i] != 0 && uboSize[i] > 0) GL30C.glBindBufferRange(0x8A11, i, uboBuf[i], uboStart[i], uboSize[i]);//GL_UNIFORM_BUFFER
            else GL30C.glBindBufferBase(0x8A11, i, uboBuf[i]);
            if (ssboBuf[i] != 0 && ssboSize[i] > 0) GL30C.glBindBufferRange(0x90D2, i, ssboBuf[i], ssboStart[i], ssboSize[i]);//GL_SHADER_STORAGE_BUFFER
            else GL30C.glBindBufferBase(0x90D2, i, ssboBuf[i]);
        }
        GL15C.glBindBuffer(0x8A11, uboGeneral);
        GL15C.glBindBuffer(0x90D2, ssboGeneral);
    }

    /** a saved buffer name may have been deleted meanwhile (rebinding a deleted name is an error): bind 0 in that case */
    private static int buf(int name) {
        return name != 0 && GL15C.glIsBuffer(name) ? name : 0;
    }

    private static void set(int cap, boolean on) {
        if (on) GL11C.glEnable(cap); else GL11C.glDisable(cap);
    }
}
