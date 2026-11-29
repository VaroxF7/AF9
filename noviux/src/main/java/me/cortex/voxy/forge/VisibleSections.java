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
    public static boolean shouldMask(long sectionPos, long nowNanos) {
        if (SeamFade.active && SeamFade.inBand(net.minecraft.core.SectionPos.x(sectionPos), net.minecraft.core.SectionPos.z(sectionPos))) return false;//seam fade band: LOD stays under the dissolving vanilla terrain
        return !readyTranslucent.contains(sectionPos);
    }
}
