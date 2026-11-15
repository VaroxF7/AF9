package me.cortex.voxy.forge;

import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL45C;

/** Copies the shader pack's world depth (before its composite passes clear/reuse it) into a texture of our own, so the LOD can be depth tested against real terrain. */
public final class PackDepthCapture {
    private PackDepthCapture() {}

    private static int tex, w, h, fmt, srcFbo, dstFbo;
    private static boolean logged;

    /** returns the texture id of the copy, or 0 */
    public static int capture(int srcTex) {
        if (srcTex == 0) return 0;
        int sw = GL45C.glGetTextureLevelParameteri(srcTex, 0, GL11C.GL_TEXTURE_WIDTH);
        int sh = GL45C.glGetTextureLevelParameteri(srcTex, 0, GL11C.GL_TEXTURE_HEIGHT);
        int sf = GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x1003 /*GL_TEXTURE_INTERNAL_FORMAT*/);
        int stencilBits = GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x88F1 /*GL_TEXTURE_STENCIL_SIZE*/);
        if (!logged) {
            logged = true;
            Logger.info("voxy pack depth: tex=" + srcTex + " size=" + sw + "x" + sh + " fmt=0x" + Integer.toHexString(sf) + " stencilBits=" + stencilBits
                    + " depthBits=" + GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x884A) + " depthType=0x" + Integer.toHexString(GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x8C16)));
        }
        if (sw <= 0 || sh <= 0) return 0;
        boolean ds = stencilBits > 0;
        //a depth blit needs identical formats on both sides. Minecraft (and with it the pack) creates its depth texture with the UNSIZED GL_DEPTH_COMPONENT (reported as 0x1902),
        // the driver picks the real format: AMD and NVIDIA may pick different ones, so the copy is sized after what the driver actually stored (depth bits and type)
        int depthBits = GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x884A /*GL_TEXTURE_DEPTH_SIZE*/);
        int depthType = GL45C.glGetTextureLevelParameteri(srcTex, 0, 0x8C16 /*GL_TEXTURE_DEPTH_TYPE*/);
        boolean isFloat = sf == 0x8CAC || sf == 0x8CAD || depthType == GL11C.GL_FLOAT;
        int dstFmt;
        if (isFloat) dstFmt = ds ? 0x8CAD : 0x8CAC;//DEPTH32F(_STENCIL8)
        else if (ds) dstFmt = 0x88F0;//DEPTH24_STENCIL8
        else if (sf == 0x81A5 || depthBits == 16) dstFmt = 0x81A5;//DEPTH_COMPONENT16
        else if (sf == 0x81A7 || depthBits == 32) dstFmt = 0x81A7;//DEPTH_COMPONENT32
        else dstFmt = 0x81A6;//DEPTH_COMPONENT24
        if (tex == 0 || sw != w || sh != h || dstFmt != fmt) {
            if (tex != 0) { GL11C.glDeleteTextures(tex); GL30C.glDeleteFramebuffers(srcFbo); GL30C.glDeleteFramebuffers(dstFbo); }
            tex = GL45C.glCreateTextures(GL11C.GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(tex, 1, dstFmt, sw, sh);
            GL45C.glTextureParameteri(tex, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GL45C.glTextureParameteri(tex, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            srcFbo = GL45C.glCreateFramebuffers();
            dstFbo = GL45C.glCreateFramebuffers();
            int att = ds ? GL30C.GL_DEPTH_STENCIL_ATTACHMENT : GL30C.GL_DEPTH_ATTACHMENT;
            GL45C.glNamedFramebufferTexture(dstFbo, att, tex, 0);
            w = sw; h = sh; fmt = dstFmt;
        }
        int att = ds ? GL30C.GL_DEPTH_STENCIL_ATTACHMENT : GL30C.GL_DEPTH_ATTACHMENT;
        GL45C.glNamedFramebufferTexture(srcFbo, att, srcTex, 0);
        GL45C.glBlitNamedFramebuffer(srcFbo, dstFbo, 0, 0, sw, sh, 0, 0, sw, sh, GL11C.GL_DEPTH_BUFFER_BIT, GL11C.GL_NEAREST);
        return tex;
    }
}
