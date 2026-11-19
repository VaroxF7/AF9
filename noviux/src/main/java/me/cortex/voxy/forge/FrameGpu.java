package me.cortex.voxy.forge;

import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;

import java.util.LinkedHashMap;

/**
 * GPU time of the whole frame split at the level render stage events (GL_TIMESTAMP queries, read back later, never blocking).
 * A stamp's interval is attributed to the stage that ENDS at the stamp, e.g. "AFTER_SOLID_BLOCKS" = everything between the previous stamp and that event
 * ("shadow" entries are the stage events dispatched while the shader pack renders its shadow map). Timestamp differences include GPU idle time, so a
 * CPU side stall shows up in the stage after the stall.
 */
public final class FrameGpu {
    private FrameGpu() {}

    /** GPU timestamp queries are debug facilities (see GpuProfile.ENABLED): off in normal play */
    public static final boolean ENABLED = GpuProfile.ENABLED;

    private static final int RING = 8, MAX = 40;

    private static final class Frame {
        final int[] ids = new int[MAX];
        final String[] names = new String[MAX];
        int n;
        boolean pending;
    }

    private static final Frame[] FRAMES = new Frame[RING];
    private static int cur = -1;
    private static boolean active;
    private static final LinkedHashMap<String, Long> NANOS = new LinkedHashMap<>();
    private static long samples;

    static {
        for (int i = 0; i < RING; i++) FRAMES[i] = new Frame();
    }

    public static void begin() {
        if (!ENABLED) return;
        try {
            collect();
            cur = (cur + 1) % RING;
            var f = FRAMES[cur];
            f.n = 0;
            f.pending = false;
            active = true;
            stamp("frameStart");
        } catch (Throwable t) {
            active = false;
        }
    }

    public static void stamp(String name) {
        if (!active) return;
        var f = FRAMES[cur];
        if (f.n >= MAX) return;
        if (f.ids[f.n] == 0) f.ids[f.n] = GL15C.glGenQueries();
        GL33C.glQueryCounter(f.ids[f.n], GL33C.GL_TIMESTAMP);
        f.names[f.n++] = name;
    }

    public static void end() {
        if (!active) return;
        stamp("guiAndEnd");
        FRAMES[cur].pending = true;
        active = false;
    }

    private static void collect() {
        for (int i = 0; i < RING; i++) {
            var f = FRAMES[i];
            if (!f.pending || f.n < 2) continue;
            if (GL15C.glGetQueryObjecti(f.ids[f.n - 1], GL15C.GL_QUERY_RESULT_AVAILABLE) == 0) continue;
            long first = GL33C.glGetQueryObjecti64(f.ids[0], GL15C.GL_QUERY_RESULT);
            long prev = first;
            for (int k = 1; k < f.n; k++) {
                long now = GL33C.glGetQueryObjecti64(f.ids[k], GL15C.GL_QUERY_RESULT);
                NANOS.merge(f.names[k], now - prev, Long::sum);
                prev = now;
            }
            NANOS.merge("FRAME.total", prev - first, Long::sum);
            samples++;
            f.pending = false;
        }
    }

    public static String summaryAndReset() {
        if (samples == 0) return "voxy frame gpu ms: no samples yet";
        var sb = new StringBuilder("voxy frame gpu ms per stage (").append(samples).append(" frames):");
        for (var e : NANOS.entrySet()) sb.append(' ').append(e.getKey()).append('=').append(String.format("%.2f", e.getValue() / (double) samples / 1.0e6));
        NANOS.clear();
        samples = 0;
        return sb.toString();
    }

    /** free video memory as reported by GL_ATI_meminfo (AMD: texture pool, buffer pool) or GL_NVX_gpu_memory_info (NVIDIA: free / total dedicated), in MB; "n/a" if unsupported */
    public static String vram() {
        try {
            var caps = org.lwjgl.opengl.GL.getCapabilities();
            if (!caps.GL_ATI_meminfo && caps.GL_NVX_gpu_memory_info) {
                int free = org.lwjgl.opengl.GL11C.glGetInteger(0x9049);//GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX (KB)
                int total = org.lwjgl.opengl.GL11C.glGetInteger(0x9047);//GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX (KB)
                int evicted = org.lwjgl.opengl.GL11C.glGetInteger(0x904B);//GPU_MEMORY_INFO_EVICTED_MEMORY_NVX (KB)
                return "vram free MB: " + free / 1024 + " of " + total / 1024 + " (evicted " + evicted / 1024 + ")";
            }
            if (!caps.GL_ATI_meminfo) return "vram free: n/a";
            int[] tex = new int[4], vbo = new int[4];
            org.lwjgl.opengl.GL11C.glGetIntegerv(0x87FC, tex);//TEXTURE_FREE_MEMORY_ATI
            org.lwjgl.opengl.GL11C.glGetIntegerv(0x87FB, vbo);//VBO_FREE_MEMORY_ATI
            return "vram free MB: texturePool=" + tex[0] / 1024 + " (largest block " + tex[1] / 1024 + ") bufferPool=" + vbo[0] / 1024 + " (largest block " + vbo[1] / 1024 + ")";
        } catch (Throwable t) {
            return "vram free: n/a";
        }
    }
}
