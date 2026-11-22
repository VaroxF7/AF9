package me.cortex.voxy.common.util;


/** Local Forge 1.20.1 port: thread affinity and priority tweaks are disabled (no-ops). */
public class ThreadUtils {
    public static final int WIN32_THREAD_PRIORITY_TIME_CRITICAL = 15;
    public static final int WIN32_THREAD_PRIORITY_LOWEST = -2;
    public static final int WIN32_THREAD_MODE_BACKGROUND_BEGIN = 0x00010000;
    public static final int WIN32_THREAD_MODE_BACKGROUND_END = 0x00020000;
    /** without LWJGL's Platform class, which a dedicated server lacks */
    public static boolean osIsWindows() { return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows"); }
    public static boolean osIsLinux() { String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT); return os.startsWith("linux") || os.contains("nux"); }
    public static final boolean isWindows = ThreadUtils.osIsWindows();
    public static final boolean isLinux = ThreadUtils.osIsLinux();

    public static boolean SetThreadSelectedCpuSetMasksWin32(long mask) { return false; }
    public static boolean SetThreadSelectedCpuSetMasksWin32(long[] masks, short[] groups) { return false; }
    public static boolean SetSelfThreadPriorityWin32(int priority) { return false; }
    public static boolean schedSetaffinityLinux(long masks[]) { return false; }
}
