package me.cortex.voxy.client.iris;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.opengl.GL45C;

/** 1x1 black texture standing in for render targets this Oculus build does not have (Photon's colortex16, distant water data): reads as "no data". */
public final class VoxyDummyTexture {
    private VoxyDummyTexture() {}
    private static int tex;

    private static int farDepth;

    /**
     * 1x1 texture holding 1.0 (the cleared/far depth): what vxDepthTexOpaque/vxDepthTexTrans read as while no LOD pipeline provides them (LOD switched off or not created yet,
     * shader pack fallback modes). Texture name 0 reads as 0.0 = "LOD terrain at the camera", which made packs such as Photon treat every sky pixel as LOD terrain (black frame).
     */
    public static int farDepthId() {
        if (farDepth == 0) {
            farDepth = GL45C.glCreateTextures(GL11C.GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(farDepth, 1, org.lwjgl.opengl.GL30C.GL_R32F, 1, 1);
            GL44C.glClearTexImage(farDepth, 0, GL11C.GL_RED, GL11C.GL_FLOAT, new float[]{1.0f});
        }
        return farDepth;
    }

    public static int id() {
        if (tex == 0) {
            tex = GL45C.glCreateTextures(GL11C.GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(tex, 1, GL11C.GL_RGBA8, 1, 1);
            GL44C.glClearTexImage(tex, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        }
        return tex;
    }
}
