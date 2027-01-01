package com.ashfall.lod.seedgen;

import net.minecraft.world.level.chunk.ChunkAccess;

/** Where finished chunks go: the LOD world of the dimension the player is in. Called from many threads at once. */
public interface SeedTarget {

    /** Light at a block position: block light in the low four bits, sky light in the next four. */
    interface Light {
        int light(int x, int y, int z);
    }

    /** True if the LODs already hold this chunk, whether from a visit or from SeedGen. */
    boolean hasChunk(int chunkX, int chunkZ);

    /** True if the LODs hold this chunk from a visit. Such a chunk is never replaced by SeedGen. */
    boolean hasRealChunk(int chunkX, int chunkZ);

    /** Says which {@linkplain SeedVersion version} of the land comes now. SeedGen's chunks of another one count as missing from here on. */
    default void setVersion(long version) {
    }

    void accept(ChunkAccess chunk, Light light);
}
