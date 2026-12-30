package com.ashfall.lod.core;

/**
 * 64-bit packed hierarchical octree section key for Ashfall's 5-level LOD tree.
 *
 * <p>Levels:
 * <ul>
 *   <li>L0: 1 block/voxel  (section = 32 blocks  = 2 chunks)</li>
 *   <li>L1: 2 blocks/voxel (section = 64 blocks  = 4 chunks)</li>
 *   <li>L2: 4 blocks/voxel (section = 128 blocks = 8 chunks)</li>
 *   <li>L3: 8 blocks/voxel (section = 256 blocks = 16 chunks)</li>
 *   <li>L4: 16 blocks/voxel (section = 512 blocks = 32 chunks; 16-section radius = 512 chunks)</li>
 * </ul>
 *
 * <pre>
 * Bit layout (64 bits):
 *   [0..3]   ( 4 bits) level (0..4)
 *   [4..25]  (22 bits signed) x (-2,097,152 .. +2,097,151)
 *   [26..41] (16 bits signed) y (-32,768 .. +32,767)
 *   [42..63] (22 bits signed) z (-2,097,152 .. +2,097,151)
 * </pre>
 */
public final class SectionKey {

    public static final int LEVEL_MIN = 0;
    public static final int LEVEL_MAX = 4;
    public static final int NUM_LEVELS = 5;

    public static final int SECTION_SHIFT = 5;
    public static final int SECTION_SIZE = 1 << SECTION_SHIFT; // 32
    public static final int SECTION_MASK = SECTION_SIZE - 1;   // 31
    public static final int VOXEL_COUNT = SECTION_SIZE * SECTION_SIZE * SECTION_SIZE; // 32768

    private static final int SHIFT_LEVEL = 0;
    private static final int SHIFT_X = 4;
    private static final int SHIFT_Y = 26;
    private static final int SHIFT_Z = 42;

    private static final long MASK_LEVEL = 0xFL;
    private static final long MASK_22 = 0x3FFFFFL;
    private static final long MASK_16 = 0xFFFFL;

    private SectionKey() {}

    public static long pack(int level, int x, int y, int z) {
        if (level < LEVEL_MIN || level > LEVEL_MAX) {
            throw new IllegalArgumentException("LOD level out of range [0..4]: " + level);
        }
        return ((level & MASK_LEVEL) << SHIFT_LEVEL)
                | ((x & MASK_22) << SHIFT_X)
                | ((y & MASK_16) << SHIFT_Y)
                | ((z & MASK_22) << SHIFT_Z);
    }

    public static long fromBlockPos(int level, int blockX, int blockY, int blockZ) {
        int shift = SECTION_SHIFT + level;
        return pack(level, blockX >> shift, blockY >> shift, blockZ >> shift);
    }

    public static int level(long key) {
        return (int) ((key >>> SHIFT_LEVEL) & MASK_LEVEL);
    }

    public static int x(long key) {
        int raw = (int) ((key >>> SHIFT_X) & MASK_22);
        return (raw << 10) >> 10; // sign-extend 22-bit signed int
    }

    public static int y(long key) {
        int raw = (int) ((key >>> SHIFT_Y) & MASK_16);
        return (raw << 16) >> 16; // sign-extend 16-bit signed int
    }

    public static int z(long key) {
        int raw = (int) ((key >>> SHIFT_Z) & MASK_22);
        return (raw << 10) >> 10; // sign-extend 22-bit signed int
    }

    public static int voxelSizeBlocks(int level) {
        return 1 << level;
    }

    public static int sectionSpanBlocks(int level) {
        return SECTION_SIZE << level;
    }

    public static int minBlockX(long key) {
        return x(key) << (SECTION_SHIFT + level(key));
    }

    public static int minBlockY(long key) {
        return y(key) << (SECTION_SHIFT + level(key));
    }

    public static int minBlockZ(long key) {
        return z(key) << (SECTION_SHIFT + level(key));
    }

    public static boolean hasParent(long key) {
        return level(key) < LEVEL_MAX;
    }

    public static long parent(long key) {
        int lvl = level(key);
        if (lvl >= LEVEL_MAX) {
            throw new IllegalStateException("Root LOD level " + lvl + " has no parent");
        }
        return pack(lvl + 1, x(key) >> 1, y(key) >> 1, z(key) >> 1);
    }

    public static long child(long key, int octantX, int octantY, int octantZ) {
        int lvl = level(key);
        if (lvl <= LEVEL_MIN) {
            throw new IllegalStateException("Leaf LOD level 0 has no child");
        }
        return pack(lvl - 1, (x(key) << 1) | (octantX & 1), (y(key) << 1) | (octantY & 1), (z(key) << 1) | (octantZ & 1));
    }

    public static long offset(long key, int dx, int dy, int dz) {
        return pack(level(key), x(key) + dx, y(key) + dy, z(key) + dz);
    }

    public static String format(long key) {
        return "L" + level(key) + "(" + x(key) + "," + y(key) + "," + z(key) + ")";
    }
}
