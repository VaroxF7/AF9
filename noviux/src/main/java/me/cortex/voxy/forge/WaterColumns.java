package me.cortex.voxy.forge;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Chunk columns in which vanilla (Embeddium) really draws water this frame. LOD water is discarded exactly there and drawn everywhere else, so no seabed is left bare. */
public final class WaterColumns {
    private WaterColumns() {}

    public static final int SIZE = 256;
    public static int originX, originZ;
    private static int tex = 0;
    private static ByteBuffer buf;

    public static int texture() {
        return tex;
    }

    public static void update(int camChunkX, int camChunkZ, LongOpenHashSet translucentSections) {
        if (tex == 0) {
            tex = GL45C.glCreateTextures(GL45C.GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(tex, 1, GL45C.GL_R8, SIZE, SIZE);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_NEAREST);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_NEAREST);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_CLAMP_TO_EDGE);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_CLAMP_TO_EDGE);
            buf = MemoryUtil.memAlloc(SIZE * SIZE);
        }
        originX = camChunkX - SIZE / 2;
        originZ = camChunkZ - SIZE / 2;
        MemoryUtil.memSet(buf, 0);
        for (long pos : translucentSections) {
            int x = SectionPos.x(pos) - originX, z = SectionPos.z(pos) - originZ;
            if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) continue;
            buf.put(z * SIZE + x, (byte) 255);
        }
        buf.position(0).limit(SIZE * SIZE);
        //another mod can leave a pixel unpack buffer bound; the pointer would then be read as a buffer offset and crash the driver
        int oldPbo = GL45C.glGetInteger(GL45C.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL45C.glBindBuffer(GL45C.GL_PIXEL_UNPACK_BUFFER, 0);
        int oldAlign = GL45C.glGetInteger(GL45C.GL_UNPACK_ALIGNMENT);
        int oldSkipP = GL45C.glGetInteger(GL45C.GL_UNPACK_SKIP_PIXELS), oldSkipR = GL45C.glGetInteger(GL45C.GL_UNPACK_SKIP_ROWS);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_PIXELS, 0);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_ROWS, 0);
        int oldRow = GL45C.glGetInteger(GL45C.GL_UNPACK_ROW_LENGTH);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ALIGNMENT, 1);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ROW_LENGTH, 0);
        GL45C.glTextureSubImage2D(tex, 0, 0, 0, SIZE, SIZE, GL45C.GL_RED, GL45C.GL_UNSIGNED_BYTE, buf);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ALIGNMENT, oldAlign);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_PIXELS, oldSkipP);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_ROWS, oldSkipR);
        GL45C.glBindBuffer(GL45C.GL_PIXEL_UNPACK_BUFFER, oldPbo);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ROW_LENGTH, oldRow);
    }
}
