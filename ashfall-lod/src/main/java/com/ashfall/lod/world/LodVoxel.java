package com.ashfall.lod.world;

/**
 * Bit layout of one LOD voxel.
 *
 * <pre>
 * bits  0..15  model id (0 = air)
 * bits 16..27  biome id (0 for air)
 * bits 28..31  block light
 * bits 32..35  darkness of the sky light (15 - sky light)
 * </pre>
 *
 * The sky light is stored inverted so that open air under full daylight is exactly {@code 0}. A section that was never
 * stored therefore reads as open sky, which is what is above every surface. Opaque voxels carry no light.
 *
 * <p>Model ids from {@link #MAX_MODELS} on are never stored. The renderer uses them for blocks that look different next to
 * certain neighbours.
 */
public final class LodVoxel {

    public static final long OPEN_AIR = 0L;
    public static final int MAX_MODELS = 1 << 15;
    /** How many ids there are above {@link #MAX_MODELS}. */
    public static final int VARIANTS = 1 << 15;
    public static final int MAX_BIOMES = 1 << 12;

    private LodVoxel() {}

    public static long air(int blockLight, int skyLight) {
        return (long) (blockLight & 15) << 28 | (long) (15 - (skyLight & 15)) << 32;
    }

    public static long opaque(int model, int biome) {
        return (long) (model & 0xFFFF) | (long) (biome & 0xFFF) << 16;
    }

    public static long lit(int model, int biome, int blockLight, int skyLight) {
        return opaque(model, biome) | air(blockLight, skyLight);
    }

    public static int model(long voxel) {
        return (int) voxel & 0xFFFF;
    }

    public static int biome(long voxel) {
        return (int) (voxel >>> 16) & 0xFFF;
    }

    public static int blockLight(long voxel) {
        return (int) (voxel >>> 28) & 15;
    }

    public static int skyLight(long voxel) {
        return 15 - ((int) (voxel >>> 32) & 15);
    }

    /** @return {@code blockLight | skyLight << 4} */
    public static int light(long voxel) {
        return blockLight(voxel) | skyLight(voxel) << 4;
    }
}
