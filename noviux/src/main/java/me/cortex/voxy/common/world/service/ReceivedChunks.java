package me.cortex.voxy.common.world.service;

import java.util.concurrent.ConcurrentHashMap;

/**
 * The chunk columns this client holds right now (received from the server and not unloaded). The client thread keeps it, SeedGen's workers read
 * it: only these chunks have real LODs coming, so only these may be left out of a fill. The view distance alone says too little: the server
 * sends a rounded area that misses the corners of the view square, and a player who moves on leaves chunks behind that never arrived.
 */
public final class ReceivedChunks {
    private final ConcurrentHashMap<Long, Boolean> chunks = new ConcurrentHashMap<>();
    /** every chunk that arrived since the world was entered, also those that are gone again */
    private final ConcurrentHashMap<Long, Boolean> seen = new ConcurrentHashMap<>();

    /** same packing as {@code ChunkPos.asLong} */
    private static long key(int x, int z) {
        return (x & 0xFFFFFFFFL) | ((z & 0xFFFFFFFFL) << 32);
    }

    public void add(int x, int z) {
        this.chunks.put(key(x, z), Boolean.TRUE);
        this.seen.put(key(x, z), Boolean.TRUE);
    }

    public void remove(int x, int z) {
        this.chunks.remove(key(x, z));
    }

    public void clear() {
        this.chunks.clear();
        this.seen.clear();
    }

    /** the received chunks of the 8x8 tile starting at this chunk: bit {@code z * 8 + x} */
    public long tileMask(int tileChunkX, int tileChunkZ) {
        return mask(this.chunks, tileChunkX, tileChunkZ);
    }

    /** the same for the chunks that were here at some time since the world was entered */
    public long seenMask(int tileChunkX, int tileChunkZ) {
        return mask(this.seen, tileChunkX, tileChunkZ);
    }

    private static long mask(ConcurrentHashMap<Long, Boolean> chunks, int tileChunkX, int tileChunkZ) {
        long mask = 0L;
        for (int z = 0; z < 8; z++) {
            for (int x = 0; x < 8; x++) {
                if (chunks.containsKey(key(tileChunkX + x, tileChunkZ + z))) mask |= 1L << (z * 8 + x);
            }
        }
        return mask;
    }
}
