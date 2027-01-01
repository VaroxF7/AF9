package com.ashfall.lod.world;

/**
 * Light lookup used while a chunk is turned into LOD voxels.
 */
@FunctionalInterface
public interface LightSource {

    /** Full daylight, no block light. */
    LightSource DAYLIGHT = (x, y, z) -> 15 << 4;

    /**
     * @return {@code blockLight | skyLight << 4} (0..15 each) at a world block position
     */
    int light(int x, int y, int z);
}
