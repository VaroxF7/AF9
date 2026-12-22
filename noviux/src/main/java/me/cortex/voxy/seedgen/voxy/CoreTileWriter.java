package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.seedgen.core.SeedCore;
import me.cortex.voxy.seedgen.core.SeedTile;

/**
 * Stores tiles of finished SeedGen chunks the way Voxy stores real ones: every section goes through Voxy's own conversion and mipping, so each level of detail holds the
 * words the real chunk will put there. A tile far away keeps only the levels it is drawn with.
 */
final class CoreTileWriter {
    private final WorldEngine engine;
    private final FillStats stats;
    private final LadderWriter ladder;
    private final Runnable beforeWrite;
    private final SeedTile tile;

    CoreTileWriter(SeedCore core, WorldEngine engine, FillStats stats, LadderWriter ladder, Runnable beforeWrite) {
        this.engine = engine;
        this.stats = stats;
        this.ladder = ladder;
        this.beforeWrite = beforeWrite;
        this.tile = new SeedTile(core, engine.getMapper());
    }

    /**
     * @param finest   the finest level that is stored (0: block for block)
     * @param coarsest the coarsest one that is still missing
     */
    boolean write(int tileX, int tileZ, long skipped, int finest, int coarsest) {
        long started = System.nanoTime();
        int chunkX = tileX * SeedTile.CHUNKS;
        int chunkZ = tileZ * SeedTile.CHUNKS;
        if (!this.tile.make(chunkX, chunkZ, skipped)) return false;
        long made = System.nanoTime();
        this.beforeWrite.run();
        long writing = System.nanoTime();
        try {
            int[] sections = {0};
            if (finest == 0) {
                this.tile.sections(voxels -> {
                    WorldVoxilizedSectionMipper.mipSection(voxels, this.engine.getMapper());
                    WorldUpdater.insertUpdate(this.engine, voxels);
                    sections[0]++;
                });
                this.stats.sectionsWritten.add(sections[0]);
            } else {
                this.ladder.beginTile(chunkX, chunkZ, skipped, finest, coarsest);
                this.tile.sections(voxels -> {
                    WorldVoxilizedSectionMipper.mipSection(voxels, this.engine.getMapper());
                    this.ladder.writeVoxelized(voxels, finest);
                });
                this.ladder.endTile();
            }
        } finally {
            this.tile.done();
        }
        int chunks = 64 - Long.bitCount(skipped);
        this.stats.chunksWritten.add(chunks);
        this.stats.columns.add(chunks * 256L);
        this.stats.fillNanos.add(made - started);
        this.stats.writeNanos.add(System.nanoTime() - writing);
        return true;
    }
}
