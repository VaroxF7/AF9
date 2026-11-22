package me.cortex.voxy.forge;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;

/**
 * Tracks client chunk-section ingest state across Embeddium's meshing pipeline and
 * {@link ClientHooks} chunk-load / tick / unload hooks so:
 * <ul>
 *   <li>Sections already built by Embeddium ({@code ClonedChunkSection}) are skipped by {@code ClientHooks} polling (zero redundant snapshot/voxelization).</li>
 *   <li>Underground/occluded or border sections that Embeddium does not mesh are still ingested cleanly once lighting is ready.</li>
 *   <li>Section rebuilds triggered by block or light edits always re-ingest cleanly.</li>
 *   <li>Chunk unload does zero work when all sections of a column are already ingested and clean.</li>
 * </ul>
 */
public final class ChunkIngestTracker {
    private static final LongOpenHashSet INGESTED = new LongOpenHashSet();
    private static final LongOpenHashSet DIRTY = new LongOpenHashSet();

    private ChunkIngestTracker() {}

    public static synchronized void clear() {
        INGESTED.clear();
        DIRTY.clear();
    }

    public static synchronized void onChunkLoaded(int cx, int cz, int minSection, int maxSectionExclusive) {
        for (int y = minSection; y < maxSectionExclusive; y++) {
            long pos = SectionPos.asLong(cx, y, cz);
            INGESTED.remove(pos);
            DIRTY.remove(pos);
        }
    }

    /** Marks a section dirty when Embeddium schedules a rebuild (block, fluid, or light edit). */
    public static synchronized void onScheduleRebuild(int sx, int sy, int sz) {
        long pos = SectionPos.asLong(sx, sy, sz);
        DIRTY.add(pos);
        INGESTED.remove(pos);
    }

    public static synchronized boolean isDirty(int sx, int sy, int sz) {
        return DIRTY.contains(SectionPos.asLong(sx, sy, sz));
    }

    /**
     * Claims ingestion for an Embeddium {@code ChunkBuilderMeshingTask}.
     * Always ingests rebuilds; skips initial builds only if {@code ClientHooks} already ingested this section cleanly.
     */
    public static synchronized boolean claimEmbeddiumSection(int sx, int sy, int sz, boolean isRebuild) {
        long pos = SectionPos.asLong(sx, sy, sz);
        if (!isRebuild && !DIRTY.contains(pos) && INGESTED.contains(pos)) {
            return false;
        }
        DIRTY.remove(pos);
        INGESTED.add(pos);
        return true;
    }

    /**
     * Claims ingestion for a section cleared to all-air in {@code RenderSectionManager.submitRebuildTasks}.
     * Only clears when it is a rebuild or was previously marked dirty.
     */
    public static synchronized boolean claimClearedSection(int sx, int sy, int sz, boolean isRebuild) {
        long pos = SectionPos.asLong(sx, sy, sz);
        boolean wasDirty = DIRTY.remove(pos);
        if (!isRebuild && !wasDirty) {
            return false;
        }
        INGESTED.add(pos);
        return true;
    }

    /**
     * Claims an initial section for {@link ClientHooks} chunk-load ingest.
     * Returns {@code false} if Embeddium already ingested this section cleanly and it is not dirty.
     */
    public static synchronized boolean claimForChunkLoad(int cx, int sy, int cz) {
        long pos = SectionPos.asLong(cx, sy, cz);
        if (INGESTED.contains(pos) && !DIRTY.contains(pos)) {
            return false;
        }
        DIRTY.remove(pos);
        INGESTED.add(pos);
        return true;
    }

    /** Releases a claim if chunk-load ingest failed (for example lighting was not ready yet). */
    public static synchronized void rollbackColumnClaim(int cx, int cz, int minSection, int maxSectionExclusive) {
        for (int y = minSection; y < maxSectionExclusive; y++) {
            INGESTED.remove(SectionPos.asLong(cx, y, cz));
        }
    }

    /**
     * Called on chunk unload. Removes all tracked sections in {@code [minSection, maxSectionExclusive)} and
     * populates {@code outNeedsIngestMask} (if {@code null}, returns whether any section needed fallback ingest).
     * Index {@code y - minSection} is set to {@code true} if that section was never ingested or was still dirty.
     */
    public static synchronized boolean onChunkUnloaded(int cx, int cz, int minSection, int maxSectionExclusive, boolean[] outNeedsIngest) {
        boolean any = false;
        int len = maxSectionExclusive - minSection;
        for (int i = 0; i < len; i++) {
            long pos = SectionPos.asLong(cx, minSection + i, cz);
            boolean wasIngested = INGESTED.remove(pos);
            boolean wasDirty = DIRTY.remove(pos);
            boolean needed = !wasIngested || wasDirty;
            if (outNeedsIngest != null && i < outNeedsIngest.length) {
                outNeedsIngest[i] = needed;
            }
            any |= needed;
        }
        return any;
    }

    public static synchronized boolean isHandledCleanly(int sx, int sy, int sz) {
        long pos = SectionPos.asLong(sx, sy, sz);
        return INGESTED.contains(pos) && !DIRTY.contains(pos);
    }
}
