package com.ashfall.lod.world;

import net.minecraft.world.level.chunk.DataLayer;
import org.jetbrains.annotations.Nullable;

/**
 * Light of one chunk from its light sections.
 *
 * @param minY       lowest block
 * @param blockLight per chunk section, {@code null} where it is dark
 * @param skyLight   per chunk section plus the one above the world; a missing one takes the bottom row of the next one
 *                   above it, or full daylight
 */
record ChunkLight(int minY, @Nullable DataLayer[] blockLight, @Nullable DataLayer[] skyLight) implements LightSource {

    @Override
    public int light(int x, int y, int z) {
        int slot = y - minY >> 4;
        DataLayer block = blockLight[slot];
        int packed = block != null ? block.get(x & 15, y & 15, z & 15) : 0;
        for (int above = slot; above < skyLight.length; above++) {
            DataLayer sky = skyLight[above];
            if (sky != null) {
                return packed | sky.get(x & 15, above == slot ? y & 15 : 0, z & 15) << 4;
            }
        }
        return packed | 15 << 4;
    }
}
