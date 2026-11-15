package me.cortex.voxy.forge;

import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GLDebugMessageCallback;

/**
 * Replaces the game's GL debug callback (which writes one log line per driver error, thousands per second when something fails every draw) by a synchronous one that
 * logs a Java stack trace for the first 20 errors (the driver gives no message text, the trace shows the failing call) and afterwards only a summary every 10 seconds.
 * Disable with -Dnoviux.gldebug=false.
 */
public final class GlErrorTrace {
    private GlErrorTrace() {}

    private static boolean installed;
    private static int traced;
    private static long windowStart = System.nanoTime();
    private static long windowCount, totalCount;
    private static GLDebugMessageCallback callback;

    public static long total() { return totalCount; }

    private static boolean syncOff;
    private static long ticks;
    /**
     * LOD frames with synchronous output when no errors show up. Synchronous debug output serialises the driver (NVIDIA's threaded driver in particular), so it is
     * only kept for the start of the session; debug/autotest runs (-Dnoviux.debugflags=true or -Dnoviux.autotest) keep it on for exact traces.
     */
    private static final long SYNC_FRAMES = Autotest.ENABLED || Boolean.getBoolean("noviux.debugflags") ? Long.MAX_VALUE : 3600;

    /** called from the render thread: after the traces are captured (or the start window is over) the synchronous output (expensive) is switched off, only the cheap counter stays */
    public static void tick() {
        if (installed && !syncOff && (traced >= 20 || ++ticks > SYNC_FRAMES)) {
            syncOff = true;
            try {
                GL11C.glDisable(GL43C.GL_DEBUG_OUTPUT_SYNCHRONOUS);
                Logger.info(traced >= 20 ? "voxy: GL error traces captured, synchronous debug output switched off" : "voxy: no GL errors in the first " + SYNC_FRAMES + " LOD frames, synchronous debug output switched off (errors are still counted)");
            } catch (Throwable ignored) {}
        }
    }

    public static void installIfRequested() {
        if (installed || "false".equals(System.getProperty("noviux.gldebug"))) return;
        installed = true;
        try {
            callback = GLDebugMessageCallback.create((source, type, id, severity, length, message, userParam) -> {
                if (type != GL43C.GL_DEBUG_TYPE_ERROR) return;
                totalCount++;
                windowCount++;
                if (traced < 20) {
                    traced++;
                    var sb = new StringBuilder("voxy GL error trace #" + traced + ": id=" + id + " severity=0x" + Integer.toHexString(severity) + " message=" + GLDebugMessageCallback.getMessage(length, message) + "\n");
                    for (var e : new Throwable().getStackTrace()) sb.append("    at ").append(e).append('\n');
                    Logger.info(sb.toString());
                    return;
                }
                long now = System.nanoTime();
                if (now - windowStart > 10_000_000_000L) {
                    Logger.info("voxy GL errors: " + windowCount + " in the last 10 s (total " + totalCount + ", per-error logging is rate limited)");
                    windowStart = now;
                    windowCount = 0;
                }
            });
            GL11C.glEnable(GL43C.GL_DEBUG_OUTPUT);
            GL11C.glEnable(GL43C.GL_DEBUG_OUTPUT_SYNCHRONOUS);
            //only errors reach the callback: the driver's other messages (NVIDIA sends buffer placement notes and performance hints) would be one JNI call each
            // for nothing, the callback ignores them anyway
            GL43C.glDebugMessageControl(GL11C.GL_DONT_CARE, GL11C.GL_DONT_CARE, GL11C.GL_DONT_CARE, (java.nio.IntBuffer) null, false);
            GL43C.glDebugMessageControl(GL11C.GL_DONT_CARE, GL43C.GL_DEBUG_TYPE_ERROR, GL11C.GL_DONT_CARE, (java.nio.IntBuffer) null, true);
            GL43C.glDebugMessageCallback(callback, 0);
            Logger.info("voxy: synchronous GL error tracing installed (first 20 errors with stack traces, then a 10 s summary)");
        } catch (Throwable t) {
            Logger.error("voxy: could not install the GL error trace", t);
        }
    }
}
