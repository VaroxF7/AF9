package me.cortex.voxy.forge;

import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldConversionFactory;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkIngestTrackerAndSnapshotTest {

    @BeforeEach
    void resetTracker() {
        ChunkIngestTracker.clear();
    }

    @Test
    void deduplicatesInitialBuildAndTracksRebuildsAndUnloadFallback() {
        ChunkIngestTracker.onChunkLoaded(3, -2, -4, 20);

        // Embeddium builds section y=4 first
        assertTrue(ChunkIngestTracker.claimEmbeddiumSection(3, 4, -2, false));
        // Duplicate initial build (e.g. if not dirty) should not bypass once claimed by load
        assertFalse(ChunkIngestTracker.claimForChunkLoad(3, 4, -2));
        // Underground section y=0 was NOT built by Embeddium, so chunk-load path must claim it
        assertTrue(ChunkIngestTracker.claimForChunkLoad(3, 0, -2));

        // Duplicate Embeddium initial build on y=0 after ClientHooks already ingested it is skipped
        assertFalse(ChunkIngestTracker.claimEmbeddiumSection(3, 0, -2, false));
        // But a REBUILD on y=0 always ingests updated snapshot
        assertTrue(ChunkIngestTracker.claimEmbeddiumSection(3, 0, -2, true));

        // If all sections were ingested, unload needs zero work
        for (int y = -4; y < 20; y++) {
            ChunkIngestTracker.claimForChunkLoad(3, y, -2);
        }
        boolean[] maskClean = new boolean[24];
        assertFalse(ChunkIngestTracker.onChunkUnloaded(3, -2, -4, 20, maskClean));

        // Re-load chunk, claim all sections, then dirty one section via scheduleRebuild without rebuilding it
        ChunkIngestTracker.onChunkLoaded(3, -2, -4, 20);
        for (int y = -4; y < 20; y++) {
            ChunkIngestTracker.claimForChunkLoad(3, y, -2);
        }
        ChunkIngestTracker.onScheduleRebuild(3, 5, -2);
        assertTrue(ChunkIngestTracker.isDirty(3, 5, -2));
        assertFalse(ChunkIngestTracker.isHandledCleanly(3, 5, -2));

        boolean[] maskDirty = new boolean[24];
        assertTrue(ChunkIngestTracker.onChunkUnloaded(3, -2, -4, 20, maskDirty));
        for (int i = 0; i < 24; i++) {
            int y = -4 + i;
            assertEquals(y == 5, maskDirty[i], "Only unbuilt dirty section y=5 must need unload ingest");
        }
    }

    @Test
    void clearedSectionRequiresRebuildOrDirtyFlag() {
        ChunkIngestTracker.onChunkLoaded(0, 0, 0, 16);
        assertFalse(ChunkIngestTracker.claimClearedSection(0, 8, 0, false));
        assertTrue(ChunkIngestTracker.claimClearedSection(0, 8, 0, true));

        ChunkIngestTracker.onScheduleRebuild(0, 9, 0);
        assertTrue(ChunkIngestTracker.claimClearedSection(0, 9, 0, false));
        assertFalse(ChunkIngestTracker.isDirty(0, 9, 0));
    }

    @Test
    void convertAirPreservesCopiedLightAgainstSourceMutation() {
        DataLayer liveBlockLight = new DataLayer();
        liveBlockLight.set(2, 5, 7, 11);
        DataLayer liveSkyLight = new DataLayer(15);

        DataLayer blCopy = liveBlockLight.copy();
        DataLayer slCopy = liveSkyLight.copy();

        // Simulate subsequent client-thread light mutation after enqueue snapshot
        liveBlockLight.set(2, 5, 7, 1);

        VoxelizedSection vs = VoxelizedSection.createEmpty().setPosition(1, 2, 3);
        WorldConversionFactory.convertAir(vs, (x, y, z) -> (byte) (slCopy.get(x, y, z) | (blCopy.get(x, y, z) << 4)));

        assertEquals(0, vs.lvl0NonAirCount);
        long expected = Mapper.airWithLight((byte) (15 | (11 << 4)));
        int idx = (5 << 8) | (7 << 4) | 2;
        assertEquals(expected, vs.section[idx]);
    }
}
