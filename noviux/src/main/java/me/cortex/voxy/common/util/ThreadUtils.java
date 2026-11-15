package me.cortex.voxy.common.util;

import org.lwjgl.system.Platform;

/** Local Forge 1.20.1 port: thread affinity and priority tweaks are disabled (no-ops). */
public class ThreadUtils {
    public static final int WIN32_THREAD_PRIORITY_TIME_CRITICAL = 15;
    public static final int WIN32_THREAD_PRIORITY_LOWEST = -2;
    public static final int WIN32_THREAD_MODE_BACKGROUND_BEGIN = 0x00010000;
    public static final int WIN32_THREAD_MODE_BACKGROUND_END = 0x00020000;
    public static final boolean isWindows = Platform.get() == Platform.WINDOWS;
    public static final boolean isLinux = Platform.get() == Platform.LINUX;

    public static boolean SetThreadSelectedCpuSetMasksWin32(long mask) { return false; }
    public static boolean SetThreadSelectedCpuSetMasksWin32(long[] masks, short[] groups) { return false; }
    public static boolean SetSelfThreadPriorityWin32(int priority) { return false; }
    public static boolean schedSetaffinityLinux(long masks[]) { return false; }
}
