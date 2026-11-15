package me.cortex.voxy.forge;

import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * World space map of the biome water colour (one texel per 16x16 blocks, wraps around every 16384 blocks), filled while LOD sections are meshed
 * and sampled with bilinear filtering by the LOD water shader, so the water colour blends smoothly across biome borders instead of changing
 * in one step at the edge of every quad. Texels hold the colour premultiplied by their weight (alpha 255 = written, 0 = nothing known), the shader divides by the
 * filtered alpha, so empty texels (land) never darken the water. Cosmetic only, client side.
 */
public final class WaterTintMap {
    private WaterTintMap() {}

    public static final int SIZE = 1024;
    public static final int CELL_SHIFT = 4;
    public static final int TEXTURE_UNIT = 4;
    private static final int[] CPU = new int[SIZE * SIZE];
    private static final AtomicIntegerArray DIRTY_ROWS = new AtomicIntegerArray(SIZE);
    private static volatile int[] biomeColour = new int[64];
    private static int tex = 0;

    /** biome id -> water colour (0xRRGGBB), set when the model factory learns a biome */
    public static synchronized void setBiome(int id, int rgb) {
        if (id < 0 || id > 4096) return;
        if (id >= biomeColour.length) biomeColour = java.util.Arrays.copyOf(biomeColour, Math.max(id + 1, biomeColour.length * 2));
        biomeColour[id] = (rgb & 0xFFFFFF) | 0xFF000000;
    }

    /** called by the mesher for a voxel of fluid that uses the biome water colour: section level, section x/z, voxel x/z inside the section */
    public static void record(int lvl, int secX, int secZ, int vx, int vz, int biomeId) {
        int[] table = biomeColour;
        if (biomeId < 0 || biomeId >= table.length) return;
        int argb = table[biomeId];
        if (argb == 0) return;
        //ABGR in memory for GL_RGBA / UNSIGNED_BYTE on a little endian int
        int abgr = 0xFF000000 | ((argb & 0xFF) << 16) | (argb & 0xFF00) | ((argb >> 16) & 0xFF);
        long bx = (((long) secX << 5) + vx) << lvl;
        long bz = (((long) secZ << 5) + vz) << lvl;
        int span = Math.max(1, (1 << lvl) >> CELL_SHIFT);//cells covered per axis by one voxel of a coarse level
        int cx0 = (int) (bx >> CELL_SHIFT), cz0 = (int) (bz >> CELL_SHIFT);
        for (int dz = 0; dz < span; dz++) {
            int row = (cz0 + dz) & (SIZE - 1);
            for (int dx = 0; dx < span; dx++) {
                CPU[row * SIZE + ((cx0 + dx) & (SIZE - 1))] = abgr;
            }
            DIRTY_ROWS.set(row, 1);
        }
    }

    /** GL thread: creates the texture on first use and uploads the rows changed since the last call */
    public static int upload() {
        if (tex == 0) {
            tex = GL45C.glCreateTextures(GL45C.GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(tex, 1, GL45C.GL_RGBA8, SIZE, SIZE);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_LINEAR);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_LINEAR);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_REPEAT);
            GL45C.glTextureParameteri(tex, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_REPEAT);
            //start with all rows uploaded (clears the undefined storage to 'nothing known')
            for (int i = 0; i < SIZE; i++) DIRTY_ROWS.set(i, 1);
        }
        int first = -1;
        ByteBuffer scratch = null;
        for (int row = 0; row <= SIZE; row++) {
            boolean dirty = row < SIZE && DIRTY_ROWS.getAndSet(row, 0) != 0;
            if (dirty && first < 0) first = row;
            if (!dirty && first >= 0) {
                final int rows = row - first;
                final int firstRow = first;
                if (scratch == null) scratch = MemoryUtil.memAlloc(SIZE * SIZE * 4);
                IntBuffer ib = scratch.asIntBuffer();
                ib.clear();
                ib.put(CPU, firstRow * SIZE, rows * SIZE);
                scratch.position(0).limit(rows * SIZE * 4);
                final ByteBuffer sc = scratch;
                unpackState(() -> GL45C.glTextureSubImage2D(tex, 0, 0, firstRow, SIZE, rows, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, sc));
                scratch.clear();
                first = -1;
            }
        }
        if (scratch != null) MemoryUtil.memFree(scratch);
        return tex;
    }

    private static ByteBuffer scratch2(ByteBuffer b) {
        return b;
    }

    /** another mod can leave unpack state set (pixel unpack buffer, row length, alignment): neutral state for the upload, restored afterwards */
    private static void unpackState(Runnable r) {
        int oldPbo = GL45C.glGetInteger(GL45C.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL45C.glBindBuffer(GL45C.GL_PIXEL_UNPACK_BUFFER, 0);
        int oldAlign = GL45C.glGetInteger(GL45C.GL_UNPACK_ALIGNMENT);
        int oldSkipP = GL45C.glGetInteger(GL45C.GL_UNPACK_SKIP_PIXELS), oldSkipR = GL45C.glGetInteger(GL45C.GL_UNPACK_SKIP_ROWS);
        int oldRow = GL45C.glGetInteger(GL45C.GL_UNPACK_ROW_LENGTH);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_PIXELS, 0);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_ROWS, 0);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ALIGNMENT, 4);
        GL45C.glPixelStorei(GL45C.GL_UNPACK_ROW_LENGTH, 0);
        try {
            r.run();
        } finally {
            GL45C.glPixelStorei(GL45C.GL_UNPACK_ALIGNMENT, oldAlign);
            GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_PIXELS, oldSkipP);
            GL45C.glPixelStorei(GL45C.GL_UNPACK_SKIP_ROWS, oldSkipR);
            GL45C.glBindBuffer(GL45C.GL_PIXEL_UNPACK_BUFFER, oldPbo);
            GL45C.glPixelStorei(GL45C.GL_UNPACK_ROW_LENGTH, oldRow);
        }
    }
}
