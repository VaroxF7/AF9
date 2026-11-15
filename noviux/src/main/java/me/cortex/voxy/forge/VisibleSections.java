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

    public static void beginCollection() {
        ready = building;
        readyTranslucent = buildingTranslucent;
        building = new LongOpenHashSet(Math.max(64, ready.size()));
        buildingTranslucent = new LongOpenHashSet(Math.max(16, readyTranslucent.size()));
        synchronized (FIRST_SEEN) {
            FIRST_SEEN.keySet().removeIf(k -> !ready.contains(k));
        }
        active = true;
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
