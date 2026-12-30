package com.ashfall.lod.core;

/**
 * Compact 8-byte (64-bit) GPU quad descriptor matching {@code common_lod.glsl} 1:1.
 *
 * <pre>
 * Bit layout (64 bits = 8 bytes):
 *   [0..4]   ( 5 bits) x            : local section X (0..31)
 *   [5..9]   ( 5 bits) y            : local section Y (0..31)
 *   [10..14] ( 5 bits) z            : local section Z (0..31)
 *   [15..17] ( 3 bits) face         : 0=+Y, 1=-Y, 2=+Z, 3=-Z, 4=+X, 5=-X
 *   [18..22] ( 5 bits) widthMinus1  : greedy U-span - 1 (0..31 -> 1..32)
 *   [23..27] ( 5 bits) heightMinus1 : greedy V-span - 1 (0..31 -> 1..32)
 *   [28..43] (16 bits) modelId      : baked atlas model index (0..65535)
 *   [44..51] ( 8 bits) lightPacked  : low 4 bits = blockLight, high 4 bits = skyLight
 *   [52..61] (10 bits) biomeTintId  : biome tint table index (0..1023)
 *   [62..63] ( 2 bits) renderLayer  : 0=OPAQUE, 1=CUTOUT, 2=TRANSLUCENT, 3=EMISSIVE
 * </pre>
 */
public final class PackedQuad {

    public static final int BYTES = Long.BYTES; // 8 bytes

    public static final int FACE_UP = 0;    // +Y
    public static final int FACE_DOWN = 1;  // -Y
    public static final int FACE_SOUTH = 2; // +Z
    public static final int FACE_NORTH = 3; // -Z
    public static final int FACE_EAST = 4;  // +X
    public static final int FACE_WEST = 5;  // -X

    public static final int LAYER_OPAQUE = 0;
    public static final int LAYER_CUTOUT = 1;
    public static final int LAYER_TRANSLUCENT = 2;
    public static final int LAYER_EMISSIVE = 3;

    private static final int SHIFT_X = 0;
    private static final int SHIFT_Y = 5;
    private static final int SHIFT_Z = 10;
    private static final int SHIFT_FACE = 15;
    private static final int SHIFT_W = 18;
    private static final int SHIFT_H = 23;
    private static final int SHIFT_MODEL = 28;
    private static final int SHIFT_LIGHT = 44;
    private static final int SHIFT_BIOME = 52;
    private static final int SHIFT_LAYER = 62;

    private PackedQuad() {}

    public static long pack(
            int x,
            int y,
            int z,
            int face,
            int width,
            int height,
            int modelId,
            int blockLight,
            int skyLight,
            int biomeTintId,
            int renderLayer
    ) {
        if (x < 0 || x > 31 || y < 0 || y > 31 || z < 0 || z > 31) {
            throw new IllegalArgumentException("Quad origin out of [0..31]: (" + x + "," + y + "," + z + ")");
        }
        if (face < 0 || face > 5) {
            throw new IllegalArgumentException("Invalid face index: " + face);
        }
        if (width < 1 || width > 32 || height < 1 || height > 32) {
            throw new IllegalArgumentException("Invalid greedy span: " + width + "x" + height);
        }
        int lightPacked = (blockLight & 0xF) | ((skyLight & 0xF) << 4);
        return ((x & 0x1FL) << SHIFT_X)
                | ((y & 0x1FL) << SHIFT_Y)
                | ((z & 0x1FL) << SHIFT_Z)
                | ((face & 0x7L) << SHIFT_FACE)
                | (((width - 1) & 0x1FL) << SHIFT_W)
                | (((height - 1) & 0x1FL) << SHIFT_H)
                | ((modelId & 0xFFFFL) << SHIFT_MODEL)
                | ((lightPacked & 0xFFL) << SHIFT_LIGHT)
                | ((biomeTintId & 0x3FFL) << SHIFT_BIOME)
                | ((renderLayer & 0x3L) << SHIFT_LAYER);
    }

    public static int x(long quad) {
        return (int) ((quad >>> SHIFT_X) & 0x1FL);
    }

    public static int y(long quad) {
        return (int) ((quad >>> SHIFT_Y) & 0x1FL);
    }

    public static int z(long quad) {
        return (int) ((quad >>> SHIFT_Z) & 0x1FL);
    }

    public static int face(long quad) {
        return (int) ((quad >>> SHIFT_FACE) & 0x7L);
    }

    public static int width(long quad) {
        return (int) (((quad >>> SHIFT_W) & 0x1FL) + 1);
    }

    public static int height(long quad) {
        return (int) (((quad >>> SHIFT_H) & 0x1FL) + 1);
    }

    public static int modelId(long quad) {
        return (int) ((quad >>> SHIFT_MODEL) & 0xFFFFL);
    }

    public static int blockLight(long quad) {
        return (int) ((quad >>> SHIFT_LIGHT) & 0xFL);
    }

    public static int skyLight(long quad) {
        return (int) ((quad >>> (SHIFT_LIGHT + 4)) & 0xFL);
    }

    public static int biomeTintId(long quad) {
        return (int) ((quad >>> SHIFT_BIOME) & 0x3FFL);
    }

    public static int renderLayer(long quad) {
        return (int) ((quad >>> SHIFT_LAYER) & 0x3L);
    }

    public static int mortonKey(long quad) {
        return MortonCode.encode3D(x(quad), y(quad), z(quad));
    }
}
