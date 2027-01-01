package com.ashfall.terrain.worldgen;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Remembers, for every noise field, the parts of {@link TerraTerrain} that are asked for the same column again and again: the biome, the height and the river bed of a
 * column all want its coast, its river and its mountain mask. All of them are pure functions of the position, so an answer from here is the number the function returns.
 *
 * <p>Threads share it without locks: two that write the same place write the same number, and one that does not see it yet works it out itself.
 */
final class TerraColumnCache {
    private static final int BITS = 6;
    /** from here on neighbouring blocks are not exact numbers in a float any more */
    private static final int EXACT = 1 << 23;

    private record Rivers(TerraRivers network, AtomicReferenceArray<TerraRivers.Sample> samples) {}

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
        AtomicReferenceArray<TerraRivers.Sample> rivers(TerraRivers network) {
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

    /** the river network of the world with this noise ({@link TerraRivers#of}) */
    volatile TerraRivers rivers;

    private final AtomicReferenceArray<Area> areas = new AtomicReferenceArray<>(1 << 2 * BITS);

    /** the cache of a noise field, null for other kinds of noise (tests) */
    static TerraColumnCache of(NoiseGenerator noise) {
        return noise instanceof OpenSimplexNoise simplex ? simplex.memo(TerraColumnCache.class, TerraColumnCache::new) : null;
    }

    /** the area of a column, null where the cache does not apply */
    static Area area(NoiseGenerator noise, int wx, int wz) {
        if (wx <= -EXACT || wx >= EXACT || wz <= -EXACT || wz >= EXACT) return null;
        TerraColumnCache cache = of(noise);
        return cache == null ? null : cache.areaAt(wx >> 4, wz >> 4);
    }

    static int at(int wx, int wz) {
        return (wz & 15) << 4 | wx & 15;
    }

    private Area areaAt(int chunkX, int chunkZ) {
        // the settings the values depend on; they only change between worlds and in tests
        int settings = (TerraConfig.tectonicTerrain ? Float.floatToRawIntBits(TerraTectonics.massifScale()) : 1) * 31 + (TerraConfig.archipelagoContinents ? Float.floatToRawIntBits(TerraConfig.sparseArchipelagoShare) : 1);
        int slot = (chunkX & (1 << BITS) - 1) << BITS | chunkZ & (1 << BITS) - 1;
        Area area = this.areas.getAcquire(slot);
        if (area == null || area.chunkX != chunkX || area.chunkZ != chunkZ || area.settings != settings) {
            area = new Area(chunkX, chunkZ, settings);
            this.areas.setRelease(slot, area);
        }
        return area;
    }
}
