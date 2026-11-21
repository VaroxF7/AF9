package me.cortex.voxy.forge;

import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;

import java.util.LinkedHashMap;

/**
 * GPU timing of the LOD hook with GL_TIMESTAMP queries (they cannot nest like GL_TIME_ELAPSED, so a timestamp is taken at every stage boundary and the duration of a stage is
 * the difference to the previous stamp) plus a GL_PRIMITIVES_GENERATED query around the whole hook (triangles drawn). Results are read back a few frames later and only
 * when already available, nothing here ever blocks. One sampled frame in a ring of six.
 */
public final class GpuProfile {
    private GpuProfile() {}

    /**
     * GPU queries are debug facilities: a GL_PRIMITIVES_GENERATED query around the LOD draw plus about a dozen GL_TIMESTAMP queries a frame are driver work Voxy itself
     * does not do (and a primitives query can keep AMD drivers from using their primitive culling path), so they only run with -Dnoviux.debugflags=true or the autotest.
     * -Dnoviux.gpuprofile=true/false overrides that either way (A/B runs of the autotest with the queries switched off).
     */
    public static final boolean ENABLED = System.getProperty("noviux.gpuprofile") != null ? Boolean.getBoolean("noviux.gpuprofile") : Autotest.ENABLED || Boolean.getBoolean("noviux.debugflags");
    /**
     * -Dnoviux.gpuprofile.primitives=false keeps the GL_TIMESTAMP stage timings but drops the GL_PRIMITIVES_GENERATED query, so an A/B run can measure what that
     * query alone costs (on AMD it can switch off the primitive culling path) with the GPU stage times still recorded on both sides.
     */
    public static final boolean PRIMITIVES = ENABLED && !"false".equalsIgnoreCase(System.getProperty("noviux.gpuprofile.primitives", "true").trim());

    private static final int RING = 6, MAX_STAMPS = 20;
    private static final int GL_PRIMITIVES_GENERATED = 0x8C87;

    private static final class Frame {
        final int[] ids = new int[MAX_STAMPS];
        final String[] names = new String[MAX_STAMPS];
        int n;
        int prim;
        boolean pending;
    }

    private static final Frame[] FRAMES = new Frame[RING];
    private static int cur = -1;
    private static boolean active;
    private static final LinkedHashMap<String, Long> NANOS = new LinkedHashMap<>();
    private static long samples, triangles;

    static {
        for (int i = 0; i < RING; i++) FRAMES[i] = new Frame();
    }

    public static void begin() {
        if (!ENABLED) return;
        try {
            collect();
            cur = (cur + 1) % RING;
            Frame f = FRAMES[cur];
            f.n = 0;
            f.pending = false;
            if (PRIMITIVES) {
                if (f.prim == 0) f.prim = GL15C.glGenQueries();
                GL15C.glBeginQuery(GL_PRIMITIVES_GENERATED, f.prim);
            }
            active = true;
            stamp("hook.start");
        } catch (Throwable t) {
            active = false;
        }
    }

    public static void stamp(String name) {
        if (!active) return;
        Frame f = FRAMES[cur];
        if (f.n >= MAX_STAMPS) return;
        if (f.ids[f.n] == 0) f.ids[f.n] = GL15C.glGenQueries();
        GL33C.glQueryCounter(f.ids[f.n], GL33C.GL_TIMESTAMP);
        f.names[f.n++] = name;
    }

    public static void end() {
        if (!active) return;
        stamp("hook.end");
        if (PRIMITIVES) GL15C.glEndQuery(GL_PRIMITIVES_GENERATED);
        FRAMES[cur].pending = true;
        active = false;
    }

    private static void collect() {
        for (int i = 0; i < RING; i++) {
            Frame f = FRAMES[i];
            if (!f.pending || f.n < 2) continue;
            int last = f.ids[f.n - 1];
            if (GL15C.glGetQueryObjecti(last, GL15C.GL_QUERY_RESULT_AVAILABLE) == 0) continue;
            long prev = GL33C.glGetQueryObjecti64(f.ids[0], GL15C.GL_QUERY_RESULT);
            long first = prev;
            for (int k = 1; k < f.n; k++) {
                long now = GL33C.glGetQueryObjecti64(f.ids[k], GL15C.GL_QUERY_RESULT);
                NANOS.merge(f.names[k], now - prev, Long::sum);
                prev = now;
            }
            NANOS.merge("hook.total", prev - first, Long::sum);
            if (PRIMITIVES && f.prim != 0 && GL15C.glGetQueryObjecti(f.prim, GL15C.GL_QUERY_RESULT_AVAILABLE) != 0) triangles += GL33C.glGetQueryObjecti64(f.prim, GL15C.GL_QUERY_RESULT);
            samples++;
            f.pending = false;
        }
    }

    /** average ms per sampled frame since the last call, e.g. "voxy gpu ms: hook.total=12.30 renderOpaque=..."; clears the accumulators */
    public static String summaryAndReset() {
        if (samples == 0) return "voxy gpu ms: no samples yet";
        var sb = new StringBuilder("voxy gpu ms (").append(samples).append(" sampled frames):");
        for (var e : NANOS.entrySet()) sb.append(' ').append(e.getKey()).append('=').append(String.format("%.2f", e.getValue() / (double) samples / 1.0e6));
        sb.append(" | LOD triangles per frame=").append(PRIMITIVES ? String.valueOf(triangles / samples) : "off (noviux.gpuprofile.primitives=false)");
        NANOS.clear();
        samples = 0;
        triangles = 0;
        return sb.toString();
    }
}
