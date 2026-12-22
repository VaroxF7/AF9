package me.cortex.voxy.seedgen.voxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import me.cortex.voxy.common.config.section.SectionSerializationStorage;
import me.cortex.voxy.common.config.storage.inmemory.MemoryStorageBackend;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.core.SeedCore;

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
