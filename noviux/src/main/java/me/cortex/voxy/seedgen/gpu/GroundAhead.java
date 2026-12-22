package me.cortex.voxy.seedgen.gpu;

import java.util.concurrent.atomic.AtomicBoolean;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import novigen.worldgen.NovigenBiomeSource;

/**
 * Lets the GPU work out the biomes and terrain heights of an area before the CPU builds its columns. The numbers are the same ones the CPU gets (that is tested in every
 * bit when the game starts), and wherever the GPU has no answer the CPU works it out, so this only changes how long it takes.
 */
public final class GroundAhead {
    private static final AtomicBoolean BROKEN = new AtomicBoolean();
    private static final AtomicBoolean ANNOUNCED = new AtomicBoolean();
    private static volatile Boolean forced;

    private GroundAhead() {}

    /** Forces the GPU on or off for a benchmark; null goes back to the setting. */
    public static void force(Boolean on) {
        forced = on;
    }

    public static boolean usable() {
        Boolean asked = forced;
        if (BROKEN.get() || !(asked != null ? asked : VoxySeedGenConfig.get().gpuFill)) return false;
        try {
            return SeedGpu.ready();
        } catch (Throwable t) {
            BROKEN.set(true);
            return false;
        }
    }

    /**
     * Works out the area on the GPU, for this thread's next columns.
     *
     * @param biomeMargin  blocks around the area whose biomes are looked at too
     * @param heightMargin blocks around the area whose heights are looked at too
     * @return true when it did; {@link #done} has to be called then
     */
    public static boolean begin(NovigenBiomeSource biomes, int x, int z, int width, int depth, int seaLevel, int biomeMargin, int heightMargin) {
        if (!usable()) return announce(false);
        try {
            NovigenBiomeSource.useGpuHeightOnThisThread(true);
            biomes.prefetchGpuBiomes(x - biomeMargin, z - biomeMargin, width + 2 * biomeMargin, depth + 2 * biomeMargin);
            biomes.prefetchGpuHeights(x - heightMargin, z - heightMargin, width + 2 * heightMargin, depth + 2 * heightMargin, seaLevel);
            return announce(true);
        } catch (Throwable t) {
            BROKEN.set(true);
            done(biomes);
            VoxySeedGen.LOGGER.warn("Voxy SeedGen: the GPU is off for this session, the CPU builds the terrain ({})", t.toString());
            return false;
        }
    }

    public static void done(NovigenBiomeSource biomes) {
        biomes.forgetGpuBiomes();
        NovigenBiomeSource.useGpuHeightOnThisThread(false);
    }

    private static boolean announce(boolean on) {
        if (!ANNOUNCED.getAndSet(true)) {
            VoxySeedGen.LOGGER.info(on ? "Voxy SeedGen: the GPU works out terrain heights and biomes ({})" : "Voxy SeedGen: the CPU works out terrain heights and biomes ({})", SeedGpu.lastKnown());
        }
        return on;
    }
}
