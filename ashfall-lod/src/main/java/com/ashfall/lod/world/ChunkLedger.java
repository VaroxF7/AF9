package com.ashfall.lod.world;

import com.ashfall.lod.storage.RocksDbSectionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which chunks are in the LOD database and whether they came from the real world or from the seed. Chunks from the seed belong to a
 * {@linkplain #setSeedVersion version} of the land; those of another version count as missing, but stay visible until they are replaced.
 */
final class ChunkLedger {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/chunks");
    /** Longs per kind for a region of 32 x 32 chunks. */
    private static final int WORDS = 16;

    private static final class Region {
        /** Real chunks, then chunks from the seed. */
        final long[] bits = new long[WORDS * 2];
        long seedVersion;

        /** Forgets the chunks from the seed if they are of another version. */
        void renew(long version) {
            if (version != 0 && version != seedVersion) {
                Arrays.fill(bits, WORDS, WORDS * 2, 0);
                seedVersion = version;
            }
        }
    }

    private final RocksDbSectionStore store;
    private final Map<Long, Region> regions = new ConcurrentHashMap<>();
    private final Set<Long> changed = ConcurrentHashMap.newKeySet();

    private volatile long seedVersion;

    /** Says which land SeedGen builds now. 0, the value before the first call, means not known: then every version counts. */
    void setSeedVersion(long version) {
        seedVersion = version;
    }

    ChunkLedger(RocksDbSectionStore store) {
        this.store = store;
    }

    private static long regionKey(int chunkX, int chunkZ) {
        return (long) (chunkX >> 5) << 32 | (chunkZ >> 5) & 0xFFFFFFFFL;
    }

    private static String storageKey(long region) {
        return "chunks." + (int) (region >> 32) + "." + (int) region;
    }

    private Region region(int chunkX, int chunkZ) {
        return regions.computeIfAbsent(regionKey(chunkX, chunkZ), this::load);
    }

    private Region load(long key) {
        Region region = new Region();
        try {
            store.getMetadata(storageKey(key)).ifPresent(text -> {
                LongBuffer words = ByteBuffer.wrap(Base64.getDecoder().decode(text)).asLongBuffer();
                words.get(region.bits, 0, Math.min(words.remaining(), region.bits.length));
                if (words.hasRemaining()) {
                    region.seedVersion = words.get();
                }
            });
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Cannot read the chunk list {}, its chunks are collected again", storageKey(key), e);
        }
        return region;
    }

    private static int bit(int chunkX, int chunkZ) {
        return (chunkZ & 31) << 5 | chunkX & 31;
    }

    boolean isReal(int chunkX, int chunkZ) {
        Region region = region(chunkX, chunkZ);
        int bit = bit(chunkX, chunkZ);
        synchronized (region) {
            return (region.bits[bit >> 6] >>> bit & 1L) != 0;
        }
    }

    boolean isKnown(int chunkX, int chunkZ) {
        Region region = region(chunkX, chunkZ);
        int bit = bit(chunkX, chunkZ);
        synchronized (region) {
            region.renew(seedVersion);
            return ((region.bits[bit >> 6] | region.bits[WORDS + (bit >> 6)]) >>> bit & 1L) != 0;
        }
    }

    void mark(int chunkX, int chunkZ, boolean fromSeed) {
        Region region = region(chunkX, chunkZ);
        int bit = bit(chunkX, chunkZ);
        int word = (fromSeed ? WORDS : 0) + (bit >> 6);
        synchronized (region) {
            region.renew(seedVersion);
            if ((region.bits[word] >>> bit & 1L) != 0) {
                return;
            }
            region.bits[word] |= 1L << bit;
        }
        changed.add(regionKey(chunkX, chunkZ));
    }

    /** The regions whose list changed since the last call, encoded. Take it before the voxels are saved. */
    Map<String, String> takeChanges() {
        Map<String, String> out = new java.util.HashMap<>();
        for (Long key : changed) {
            changed.remove(key);
            Region region = regions.get(key);
            ByteBuffer bytes = ByteBuffer.allocate((WORDS * 2 + 1) * Long.BYTES);
            synchronized (region) {
                bytes.asLongBuffer().put(region.bits).put(region.seedVersion);
            }
            out.put(storageKey(key), Base64.getEncoder().encodeToString(bytes.array()));
        }
        return out;
    }

    void write(Map<String, String> changes) throws IOException {
        for (Map.Entry<String, String> change : changes.entrySet()) {
            store.putMetadata(change.getKey(), change.getValue());
        }
    }
}
