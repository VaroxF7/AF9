package com.ashfall.lod.core;

/**
 * 64-bit packed voxel representation for Ashfall LOD sections.
 *
 * <pre>
 * Bit layout (64 bits total):
 *   [0..15]  (16 bits) modelId       : 0 = air, 1..65535 = baked block/fluid model ID
 *   [16..27] (12 bits) biomeId       : 0..4095 biome palette index
 *   [28..31] ( 4 bits) blockLight    : 0..15
 *   [32..35] ( 4 bits) skyLight      : 0..15
 *   [36..43] ( 8 bits) fluidFlags    : bit0=isFluid, bit1=isFalling, bits2..4=flowLevel(0..7),
 *                                      bit5=isWater, bit6=isLava, bit7=waterlogged
 *   [44..49] ( 6 bits) faceMask      : exposed/renderable faces (+Y,-Y,+Z,-Z,+X,-X)
 *   [50..55] ( 6 bits) materialFlags : opaque, translucent, cutout, emissive, doubleSided, tintable
 *   [56..63] ( 8 bits) metadata      : extra state/tint variant (0..255)
 * </pre>
 */
public final class PackedVoxel {

    public static final long AIR = 0L;

    // Bit shifts
    private static final int SHIFT_MODEL = 0;
    private static final int SHIFT_BIOME = 16;
    private static final int SHIFT_BLOCK_LIGHT = 28;
    private static final int SHIFT_SKY_LIGHT = 32;
    private static final int SHIFT_FLUID_FLAGS = 36;
    private static final int SHIFT_FACE_MASK = 44;
    private static final int SHIFT_MATERIAL_FLAGS = 50;
    private static final int SHIFT_METADATA = 56;

    // Masks
    public static final long MASK_MODEL = 0xFFFFL;
    public static final long MASK_BIOME = 0xFFFL;
    public static final long MASK_LIGHT = 0xFL;
    public static final long MASK_FLUID_FLAGS = 0xFFL;
    public static final long MASK_FACE_MASK = 0x3FL;
    public static final long MASK_MATERIAL_FLAGS = 0x3FL;
    public static final long MASK_METADATA = 0xFFL;

    // Fluid flags (8 bits)
    public static final int FLUID_IS_FLUID = 1 << 0;
    public static final int FLUID_IS_FALLING = 1 << 1;
    public static final int FLUID_FLOW_SHIFT = 2;
    public static final int FLUID_FLOW_MASK = 0x7 << FLUID_FLOW_SHIFT;
    public static final int FLUID_IS_WATER = 1 << 5;
    public static final int FLUID_IS_LAVA = 1 << 6;
    public static final int FLUID_WATERLOGGED = 1 << 7;

    // Face mask bits (6 bits, matching Face enum order: +Y, -Y, +Z, -Z, +X, -X)
    public static final int FACE_UP = 1 << 0;
    public static final int FACE_DOWN = 1 << 1;
    public static final int FACE_SOUTH = 1 << 2;
    public static final int FACE_NORTH = 1 << 3;
    public static final int FACE_EAST = 1 << 4;
    public static final int FACE_WEST = 1 << 5;
    public static final int FACE_ALL = 0x3F;

    // Material flags (6 bits)
    public static final int MAT_OPAQUE = 1 << 0;
    public static final int MAT_TRANSLUCENT = 1 << 1;
    public static final int MAT_CUTOUT = 1 << 2;
    public static final int MAT_EMISSIVE = 1 << 3;
    public static final int MAT_DOUBLE_SIDED = 1 << 4;
    public static final int MAT_TINTABLE = 1 << 5;

    private PackedVoxel() {}

    public static long pack(
            int modelId,
            int biomeId,
            int blockLight,
            int skyLight,
            int fluidFlags,
            int faceMask,
            int materialFlags,
            int metadata
    ) {
        if (modelId == 0) {
            return AIR;
        }
        return ((modelId & MASK_MODEL) << SHIFT_MODEL)
                | ((biomeId & MASK_BIOME) << SHIFT_BIOME)
                | ((blockLight & MASK_LIGHT) << SHIFT_BLOCK_LIGHT)
                | ((skyLight & MASK_LIGHT) << SHIFT_SKY_LIGHT)
                | ((fluidFlags & MASK_FLUID_FLAGS) << SHIFT_FLUID_FLAGS)
                | ((faceMask & MASK_FACE_MASK) << SHIFT_FACE_MASK)
                | ((materialFlags & MASK_MATERIAL_FLAGS) << SHIFT_MATERIAL_FLAGS)
                | ((metadata & MASK_METADATA) << SHIFT_METADATA);
    }

    public static long packOpaque(int modelId, int biomeId, int blockLight, int skyLight) {
        return pack(modelId, biomeId, blockLight, skyLight, 0, FACE_ALL, MAT_OPAQUE, 0);
    }

    public static long packFluid(
            int modelId,
            int biomeId,
            int blockLight,
            int skyLight,
            boolean isWater,
            boolean isFalling,
            int flowLevel
    ) {
        int flags = FLUID_IS_FLUID
                | (isFalling ? FLUID_IS_FALLING : 0)
                | ((flowLevel & 0x7) << FLUID_FLOW_SHIFT)
                | (isWater ? FLUID_IS_WATER : FLUID_IS_LAVA);
        int mat = MAT_TRANSLUCENT | (isWater ? MAT_TINTABLE : MAT_EMISSIVE);
        return pack(modelId, biomeId, blockLight, skyLight, flags, FACE_ALL, mat, 0);
    }

    public static boolean isAir(long voxel) {
        return (voxel & MASK_MODEL) == 0L;
    }

    public static int modelId(long voxel) {
        return (int) ((voxel >>> SHIFT_MODEL) & MASK_MODEL);
    }

    public static int biomeId(long voxel) {
        return (int) ((voxel >>> SHIFT_BIOME) & MASK_BIOME);
    }

    public static int blockLight(long voxel) {
        return (int) ((voxel >>> SHIFT_BLOCK_LIGHT) & MASK_LIGHT);
    }

    public static int skyLight(long voxel) {
        return (int) ((voxel >>> SHIFT_SKY_LIGHT) & MASK_LIGHT);
    }

    public static int fluidFlags(long voxel) {
        return (int) ((voxel >>> SHIFT_FLUID_FLAGS) & MASK_FLUID_FLAGS);
    }

    public static int faceMask(long voxel) {
        return (int) ((voxel >>> SHIFT_FACE_MASK) & MASK_FACE_MASK);
    }

    public static int materialFlags(long voxel) {
        return (int) ((voxel >>> SHIFT_MATERIAL_FLAGS) & MASK_MATERIAL_FLAGS);
    }

    public static int metadata(long voxel) {
        return (int) ((voxel >>> SHIFT_METADATA) & MASK_METADATA);
    }

    public static boolean isFluid(long voxel) {
        return (fluidFlags(voxel) & FLUID_IS_FLUID) != 0;
    }

    public static boolean isFallingFluid(long voxel) {
        return (fluidFlags(voxel) & FLUID_IS_FALLING) != 0;
    }

    public static int fluidFlowLevel(long voxel) {
        return (fluidFlags(voxel) & FLUID_FLOW_MASK) >>> FLUID_FLOW_SHIFT;
    }

    public static boolean isFlowingOrFallingFluid(long voxel) {
        int ff = fluidFlags(voxel);
        return (ff & FLUID_IS_FLUID) != 0 && ((ff & FLUID_IS_FALLING) != 0 || ((ff & FLUID_FLOW_MASK) != 0));
    }

    public static boolean isOpaque(long voxel) {
        return !isAir(voxel) && (materialFlags(voxel) & MAT_OPAQUE) != 0;
    }

    public static boolean isCutout(long voxel) {
        return (materialFlags(voxel) & MAT_CUTOUT) != 0;
    }

    public static boolean isTranslucent(long voxel) {
        return (materialFlags(voxel) & MAT_TRANSLUCENT) != 0;
    }

    public static boolean isEmissive(long voxel) {
        return (materialFlags(voxel) & MAT_EMISSIVE) != 0;
    }

    public static int renderLayer(long voxel) {
        int mat = materialFlags(voxel);
        if ((mat & MAT_TRANSLUCENT) != 0) {
            return PackedQuad.LAYER_TRANSLUCENT;
        }
        if ((mat & MAT_CUTOUT) != 0) {
            return PackedQuad.LAYER_CUTOUT;
        }
        if ((mat & MAT_EMISSIVE) != 0) {
            return PackedQuad.LAYER_EMISSIVE;
        }
        return PackedQuad.LAYER_OPAQUE;
    }

    public static long withFaceMask(long voxel, int newFaceMask) {
        return (voxel & ~(MASK_FACE_MASK << SHIFT_FACE_MASK))
                | ((newFaceMask & MASK_FACE_MASK) << SHIFT_FACE_MASK);
    }

    public static long withLight(long voxel, int blockLight, int skyLight) {
        long cleared = voxel & ~((MASK_LIGHT << SHIFT_BLOCK_LIGHT) | (MASK_LIGHT << SHIFT_SKY_LIGHT));
        return cleared
                | ((blockLight & MASK_LIGHT) << SHIFT_BLOCK_LIGHT)
                | ((skyLight & MASK_LIGHT) << SHIFT_SKY_LIGHT);
    }
}
