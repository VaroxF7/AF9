package me.cortex.voxy.seedgen.voxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import me.cortex.voxy.common.config.section.SectionSerializationStorage;
import me.cortex.voxy.common.config.storage.inmemory.MemoryStorageBackend;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.core.SeedChunk;
import me.cortex.voxy.seedgen.core.SeedCore;
import me.cortex.voxy.seedgen.gpu.GroundAhead;
import me.cortex.voxy.seedgen.gpu.SeedGpu;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import novigen.worldgen.NovigenBiomeSource;

/** Developer check: builds tiles into a store in memory and says how fast (see {@link me.cortex.voxy.seedgen.core.SeedSelfCheck}). */
public final class CoreTileBench {
    private CoreTileBench() {}

    public static WorldEngine engineInMemory() {
        WorldEngine engine = new WorldEngine(new SectionSerializationStorage(new MemoryStorageBackend()));
        // there is no saving service here: a section is stored as soon as it is let go
        engine.setSaveCallback((owner, section, nonBlocking, alreadyAcquired) -> {
            if (!alreadyAcquired) section.acquire();
            section.setNotDirty();
            owner.storage.saveSection(section);
            section.release();
            return true;
        });
        return engine;
    }

    /**
     * Builds the same tiles with the GPU working out the terrain and without it, and adds what came out to {@code lines}. Both are warmed up first (Java compiles its code and
     * the GPU its kernels while the first tiles are built), and they take turns so that neither is measured on a warmer computer than the other.
     */
    public static void compareGpu(SeedCore core, int tileX, int tileZ, int size, int threads, List<String> lines) throws InterruptedException {
        boolean gpu = SeedGpu.ready();
        try {
            for (int pass = 0; pass < (gpu ? 2 : 1); pass++) {
                GroundAhead.force(pass == 1);
                core.clear();
                run(core, tileX + 200, tileZ + 200, size, 0, threads);
            }
            double[] seconds = new double[2];
            long[] sums = new long[2];
            int[] order = gpu ? new int[] {1, 0, 0, 1} : new int[] {0, 0};
            for (int with : order) {
                GroundAhead.force(with == 1);
                NovigenBiomeSource.forgetGpuHeights();
                core.clear();
                seconds[with] += size * size * 64 / run(core, tileX, tileZ, size, 0, threads);
                sums[with] = checksum(core, tileX * 8, tileZ * 8, size * 8);
            }
            double chunks = size * size * 128;
            if (gpu) lines.add(String.format(Locale.ROOT, "With the GPU: %,.0f chunks per second.", chunks / seconds[1]));
            lines.add(String.format(Locale.ROOT, "Without the GPU: %,.0f chunks per second.", chunks / seconds[0]));
            if (!gpu) lines.add(SeedGpu.status().describe());
            else if (sums[0] == sums[1]) lines.add("Both made the same blocks. A fill measures by itself which one is faster and uses that.");
            else lines.add("THE BLOCKS DIFFER between the two. Please turn the GPU off in the SeedGen settings.");
        } finally {
            GroundAhead.force(null);
        }
    }

    private static long checksum(SeedCore core, int chunkX, int chunkZ, int size) {
        long sum = 0L;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < size * size; i++) {
            SeedChunk chunk = core.chunk(chunkX + i % size, chunkZ + i / size);
            for (int column = 0; column < 256; column++) {
                int top = chunk.getHighestBlock(column & 15, column >> 4);
                long hash = i * 256L + column;
                for (int y = top; y > top - 24 && y >= chunk.getMinBuildHeight(); y--) {
                    hash = hash * 1_000_003L + y * 31L + Block.BLOCK_STATE_REGISTRY.getId(chunk.getBlockState(pos.set(column & 15, y, column >> 4)));
                }
                sum += hash * 0x9E3779B97F4A7C15L;
            }
        }
        return sum;
    }

    /** builds {@code size} x {@code size} tiles from tile {@code tileX}, {@code tileZ} on and returns how many chunks a second that were */
    public static double run(SeedCore core, int tileX, int tileZ, int size, int finest, int threads) throws InterruptedException {
        WorldEngine engine = engineInMemory();
        FillStats stats = new FillStats();
        AtomicInteger next = new AtomicInteger();
        List<Thread> workers = new ArrayList<>();
        long started = System.nanoTime();
        for (int t = 0; t < threads; t++) {
            Thread worker = new Thread(() -> {
                LadderWriter ladder = new LadderWriter(engine, core.height().getMinBuildHeight(), core.height().getMaxBuildHeight(), stats);
                CoreTileWriter writer = new CoreTileWriter(core, engine, stats, ladder, () -> {});
                for (int i = next.getAndIncrement(); i < size * size; i = next.getAndIncrement()) {
                    writer.write(tileX + i % size, tileZ + i / size, 0L, finest, 4);
                }
                ladder.endPass();
            }, "SeedGen bench " + t);
            worker.start();
            workers.add(worker);
        }
        for (Thread worker : workers) worker.join();
        double seconds = (System.nanoTime() - started) / 1.0E9;
        int chunks = size * size * 64;
        VoxySeedGen.LOGGER.info(String.format(Locale.ROOT, "[selfcheck] TILES %d,%d (%d chunks, level %d up, %d threads): %.1f chunks/s, per chunk %.2f ms making, %.2f ms storing (thread time)", tileX, tileZ, chunks,
                finest, threads, chunks / seconds, stats.fillNanos.sum() / 1.0E6 / chunks, stats.writeNanos.sum() / 1.0E6 / chunks));
        VoxySeedGen.LOGGER.info("[selfcheck]   {}", core.report());
        return chunks / seconds;
    }
}
