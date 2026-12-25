package novigen.worldgen;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;
import novigen.util.OpenSimplexNoise;

/**
 * Remembers, for every noise field, the parts of {@link NovigenTerrain} that are asked for the same column again and again: the biome, the height and the river bed of a
 * column all want its coast, its river and its mountain mask. All of them are pure functions of the position, so an answer from here is the number the function returns.
 *
 * <p>Threads share it without locks: two that write the same place write the same number, and one that does not see it yet works it out itself.
 */
final class NovigenColumnCache {
    private static final int BITS = 6;
    /** from here on neighbouring blocks are not exact numbers in a float any more */
    private static final int EXACT = 1 << 23;

    private record Rivers(NovigenRivers network, AtomicReferenceArray<NovigenRivers.Sample> samples) {}

    /** the columns of one chunk; NaN where nothing is known */
    static final class Area {
        final int chunkX, chunkZ, settings;
        final float[] mountainMask = unknown();
        private volatile Rivers rivers;
        /** the continent's coast it was worked out from in the upper half, the result in the lower one, in one number so that they always belong together */
        final long[] coast = new long[256];

        Area(int chunkX, int chunkZ, int settings) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.settings = settings;
            Arrays.fill(this.coast, coast(Float.NaN, Float.NaN));
        }

        /** the samples of a river network, one per column; empty again when another network asks (another setting with the same noise) */
        AtomicReferenceArray<NovigenRivers.Sample> rivers(NovigenRivers network) {
            Rivers known = this.rivers;
            if (known == null || known.network != network) this.rivers = known = new Rivers(network, new AtomicReferenceArray<>(256));
            return known.samples;
        }

        private static float[] unknown() {
            float[] values = new float[256];
            Arrays.fill(values, Float.NaN);
            return values;
        }

        static long coast(float from, float result) {
            return (long) Float.floatToRawIntBits(from) << 32 | Float.floatToRawIntBits(result) & 0xFFFFFFFFL;
        }
    }

    /** The islands in the 3 x 3 cells around one cell of an island grid; the same for a thousand blocks around. */
    static final class Islands {
        final int cellX, cellZ;
        final float[] x = new float[9], z = new float[9], radius = new float[9];
        int count;

        Islands(int cellX, int cellZ) {
            this.cellX = cellX;
            this.cellZ = cellZ;
        }

        void add(float x, float z, float radius) {
            this.x[this.count] = x;
            this.z[this.count] = z;
            this.radius[this.count++] = radius;
        }

        /** the distance to the nearest shore, positive on an island, {@code least} when all are farther */
        float distance(float fromX, float fromZ, float least) {
            float best = least;
            for (int i = 0; i < this.count; i++) {
                float dx = fromX - this.x[i];
                float dz = fromZ - this.z[i];
                float v = this.radius[i] - (float) Math.sqrt(dx * dx + dz * dz);
                if (v > best) best = v;
            }
            return best;
        }
    }

    private static final int ISLAND_SLOTS = 8;

    /** the river network of the world with this noise ({@link NovigenRivers#of}) */
    volatile NovigenRivers rivers;

    private final AtomicReferenceArray<Area> areas = new AtomicReferenceArray<>(1 << 2 * BITS);
    private final AtomicReferenceArray<Islands> openIslands = new AtomicReferenceArray<>(ISLAND_SLOTS * ISLAND_SLOTS);
    private final AtomicReferenceArray<Islands> clusterIslands = new AtomicReferenceArray<>(ISLAND_SLOTS * ISLAND_SLOTS);

    /** the cache of a noise field, null for other kinds of noise (tests) */
    static NovigenColumnCache of(NoiseGenerator noise) {
        return noise instanceof OpenSimplexNoise simplex ? simplex.memo(NovigenColumnCache.class, NovigenColumnCache::new) : null;
    }

    /** the area of a column, null where the cache does not apply */
    static Area area(NoiseGenerator noise, int wx, int wz) {
        if (wx <= -EXACT || wx >= EXACT || wz <= -EXACT || wz >= EXACT) return null;
        NovigenColumnCache cache = of(noise);
        return cache == null ? null : cache.areaAt(wx >> 4, wz >> 4);
    }

    static int at(int wx, int wz) {
        return (wz & 15) << 4 | wx & 15;
    }

    private Area areaAt(int chunkX, int chunkZ) {
        // the settings the values depend on; they only change between worlds and in tests
        int settings = (NovigenConfig.tectonicTerrain ? Float.floatToRawIntBits(NovigenTectonics.massifScale()) : 1) * 31 + (NovigenConfig.archipelagoContinents ? Float.floatToRawIntBits(NovigenConfig.sparseArchipelagoShare) : 1);
        int slot = (chunkX & (1 << BITS) - 1) << BITS | chunkZ & (1 << BITS) - 1;
        Area area = this.areas.getAcquire(slot);
        if (area == null || area.chunkX != chunkX || area.chunkZ != chunkZ || area.settings != settings) {
            area = new Area(chunkX, chunkZ, settings);
            this.areas.setRelease(slot, area);
        }
        return area;
    }

    interface IslandFinder {
        void find(Islands into);
    }

    static Islands openIslands(NoiseGenerator noise, int cellX, int cellZ, IslandFinder finder) {
        NovigenColumnCache cache = of(noise);
        return islands(cache == null ? null : cache.openIslands, cellX, cellZ, finder);
    }

    static Islands clusterIslands(NoiseGenerator noise, int cellX, int cellZ, IslandFinder finder) {
        NovigenColumnCache cache = of(noise);
        return islands(cache == null ? null : cache.clusterIslands, cellX, cellZ, finder);
    }

    private static Islands islands(AtomicReferenceArray<Islands> known, int cellX, int cellZ, IslandFinder finder) {
        int slot = (cellX & ISLAND_SLOTS - 1) * ISLAND_SLOTS + (cellZ & ISLAND_SLOTS - 1);
        Islands islands = known == null ? null : known.getAcquire(slot);
        if (islands != null && islands.cellX == cellX && islands.cellZ == cellZ) return islands;
        islands = new Islands(cellX, cellZ);
        finder.find(islands);
        if (known != null) known.setRelease(slot, islands);
        return islands;
    }
}
