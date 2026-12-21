package me.cortex.voxy.forge;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * Sections Embeddium actually has built and visible, filled by a mixin into its VisibleChunkCollector. Masks LOD only where vanilla really draws.
 * Sections with translucent geometry (water) are only masked after they have been visible for a short while: their translucent mesh is built and sorted
 * separately and can lag behind, which left see-through holes in the sea.
 */
public final class VisibleSections {
    private VisibleSections() {}

    private static final long TRANSLUCENT_DELAY_NANOS = 1_500_000_000L;

    private static LongOpenHashSet building = new LongOpenHashSet();
    private static LongOpenHashSet buildingTranslucent = new LongOpenHashSet();
    private static volatile LongOpenHashSet ready = new LongOpenHashSet();
    private static volatile LongOpenHashSet readyTranslucent = new LongOpenHashSet();
    private static final Long2LongOpenHashMap FIRST_SEEN = new Long2LongOpenHashMap();
    public static volatile boolean active;

    /** a collection has been started since the last publish() */
    private static volatile boolean pending;

    /**
     * Embeddium starts a new collection (this runs in the VisibleChunkCollector constructor). The sets it fills are NOT used yet: the collection is only complete once the
     * traversal is over, see {@link #publish()}. Before, this method published the previous collection, so the section mask the LOD hook read in a frame was the one of the
     * PREVIOUS graph update. While the camera moves (a graph update every frame) a section that dropped out of Embeddium's visibility this frame (distance edge, occlusion, frustum)
     * was still in the mask: the LOD inside its box was discarded while vanilla no longer drew it, a hole that flickered along the seam.
     */
    public static void beginCollection() {
        building = new LongOpenHashSet(Math.max(64, building.size()));
        buildingTranslucent = new LongOpenHashSet(Math.max(16, buildingTranslucent.size()));
        pending = true;
        active = true;
    }

    /**
     * Makes the latest finished collection the current one. Called from the LOD hook (ClientHooks.fillMasks), which runs in the terrain pass of the same frame on the same
     * thread, after Embeddium's traversal of that frame is over. Without a new collection (Embeddium keeps its render lists while the camera does not move) the current set stays.
     */
    public static void publish() {
        if (!pending) return;
        pending = false;
        ready = building;
        readyTranslucent = buildingTranslucent;
        synchronized (FIRST_SEEN) {
            FIRST_SEEN.keySet().removeIf(k -> !ready.contains(k));
        }
    }

    public static void add(long sectionPos, boolean translucent) {
        building.add(sectionPos);
        if (translucent) buildingTranslucent.add(sectionPos);
        synchronized (FIRST_SEEN) {
            FIRST_SEEN.putIfAbsent(sectionPos, System.nanoTime());
        }
    }

    public static int firstSeenSize() {
        synchronized (FIRST_SEEN) { return FIRST_SEEN.size(); }
    }

    public static LongOpenHashSet currentTranslucent() {
        return readyTranslucent;
    }

    public static LongOpenHashSet current() {
        return ready;
    }

    /**
     * true if LOD should be hidden for this section. Sections that contain translucent geometry (water surfaces) are NOT masked: voxy treats a masked
     * section as an opaque occluder, so a water-surface-only section above a seabed that Embeddium culled hid the LOD seabed below it from above and
     * left pale water floating over nothing. LOD stays under them; the stencil/depth test of voxy already keeps it out wherever vanilla draws opaque terrain.
     */
    /**
     * Overlap margin (Janne 2026-12-21, flicker at the edge between real chunks and LODs): a section is only hidden from the LOD when it AND all of its neighbours
     * (the 8 neighbouring chunk columns) are drawn by vanilla. The ring of sections along the seam, and every section next to a gap in vanilla's visible set,
     * keeps its LOD. This costs nothing visible: the per-pixel stencil / depth test (setup_stencil_depth.frag + the final depth blit) still hides the LOD wherever
     * vanilla really drew opaque terrain, so the LOD only shows where vanilla left a pixel empty. Before, a section that Embeddium listed but did not draw that
     * frame (rebuilding, culled by its own distance or occlusion test) had its LOD removed too and let the sky through as flickering holes.
     * Off with -Dnoviux.maskOverlap=false.
     */
    private static final boolean OVERLAP = !"false".equalsIgnoreCase(System.getProperty("noviux.maskOverlap", "true"));
    private static LongOpenHashSet cacheReady, cacheTranslucent;
    private static long[] cacheMasked = new long[0];

    /** the sections whose LOD is hidden this frame (cached until the published collection changes) */
    public static long[] maskedSections(long nowNanos) {
        var r = ready;
        var t = readyTranslucent;
        if (r == cacheReady && t == cacheTranslucent && !SeamFade.active) return cacheMasked;
        long[] out = new long[r.size()];
        int n = 0;
        var columns = new LongOpenHashSet(Math.max(64, r.size() / 2));
        for (long pos : r) columns.add(net.minecraft.world.level.ChunkPos.asLong(net.minecraft.core.SectionPos.x(pos), net.minecraft.core.SectionPos.z(pos)));
        for (long pos : r) {
            if (!shouldMask(pos, nowNanos)) continue;
            if (OVERLAP && !surrounded(columns, pos)) continue;
            out[n++] = pos;
        }
        cacheMasked = java.util.Arrays.copyOf(out, n);
        cacheReady = r;
        cacheTranslucent = t;
        return cacheMasked;
    }

    /** all 8 neighbouring chunk columns have at least one section drawn by vanilla (empty air sections are never in the set, so the check is per column, not per y) */
    private static boolean surrounded(LongOpenHashSet columns, long pos) {
        int x = net.minecraft.core.SectionPos.x(pos), z = net.minecraft.core.SectionPos.z(pos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && !columns.contains(net.minecraft.world.level.ChunkPos.asLong(x + dx, z + dz))) return false;
            }
        }
        return true;
    }

    public static boolean shouldMask(long sectionPos, long nowNanos) {
        if (SeamFade.active && SeamFade.inBand(net.minecraft.core.SectionPos.x(sectionPos), net.minecraft.core.SectionPos.z(sectionPos))) return false;//seam fade band: LOD stays under the dissolving vanilla terrain
        return !readyTranslucent.contains(sectionPos);
    }
}
