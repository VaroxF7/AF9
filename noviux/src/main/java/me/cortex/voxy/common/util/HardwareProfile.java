package me.cortex.voxy.common.util;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.cpu.CpuLayout;

/**
 * What this computer has, found once: how many threads the background work of the mod uses follows from it. Two threads of one core share its arithmetic units,
 * and the terrain is nearly all arithmetic, so the threads of a fill that runs next to the game are counted in cores, not in logical processors.
 *
 * @param cores            physical cores that are not efficiency cores
 * @param efficiencyCores  the small cores of a processor that has two kinds
 * @param threads          logical processors
 * @param heapMb           the most memory the game may use for its own objects, in megabytes
 */
public record HardwareProfile(String processor, int cores, int efficiencyCores, int threads, long heapMb) {
    private static volatile HardwareProfile found;

    public static HardwareProfile get() {
        HardwareProfile known = found;
        if (known == null) {
            synchronized (HardwareProfile.class) {
                known = found;
                if (known == null) {
                    known = detect();
                    found = known;
                    Logger.info("Noviux hardware: " + known.describe());
                }
            }
        }
        return known;
    }

    private static HardwareProfile detect() {
        int threads = Runtime.getRuntime().availableProcessors();
        int cores = 0;
        int small = 0;
        try {
            CpuLayout.Core[] layout = CpuLayout.CORES;
            if (layout != null) {
                for (CpuLayout.Core core : layout) {
                    if (core.isEfficiency()) small++;
                    else cores++;
                }
            }
        } catch (LinkageError | RuntimeException e) {
            Logger.warn("Could not read the processor's layout: " + e);
        }
        if (cores == 0 || cores + small > threads) {
            // not known, or the process was given only a part of the processor
            cores = threads > 4 ? threads / 2 : threads;
            small = 0;
        }
        return new HardwareProfile(processorName(), cores, small, threads, Runtime.getRuntime().maxMemory() >> 20);
    }

    private static String processorName() {
        try {
            return new oshi.SystemInfo().getHardware().getProcessor().getProcessorIdentifier().getName().strip();
        } catch (LinkageError | RuntimeException e) {
            return "unknown processor";
        }
    }

    /** background threads next to a game that is being played: the render thread, the server thread and the chunk builders keep cores for themselves */
    public int fillThreads() {
        return Math.max(1, (int) Math.round(this.cores * 0.6D) + this.efficiencyCores / 2);
    }

    /** background threads for a job the player waits for */
    public int pregenThreads() {
        return Math.max(1, this.threads - Math.max(1, Math.min(2, this.threads / 4)));
    }

    public String describe() {
        return this.processor + ", " + this.cores + " cores" + (this.efficiencyCores > 0 ? " and " + this.efficiencyCores + " efficiency cores" : "") + ", " + this.threads + " threads, "
                + this.heapMb + " MB for the game";
    }
}
