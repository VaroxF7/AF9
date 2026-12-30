package com.ashfall.lod.core;

import java.util.Arrays;

/**
 * 32x32x32 voxel section (32,768 packed 64-bit voxels) with lazy XXHash64 content versioning.
 *
 * <p>Indexing order is Y-major then Z then X: {@code index = (y << 10) | (z << 5) | x},
 * giving cache-friendly horizontal slice traversal for both greedy meshing and 2x2x2 mip downsampling.
 */
public final class VoxelSection {

    public static final int SIZE = SectionKey.SECTION_SIZE; // 32
    public static final int VOLUME = SectionKey.VOXEL_COUNT; // 32768

    private final long key;
    private final long[] voxels;
    private int nonEmptyCount;
    private long contentHash;
    private boolean hashDirty;
    private boolean meshDirty;

    public VoxelSection(long key) {
        this.key = key;
        this.voxels = new long[VOLUME];
        this.nonEmptyCount = 0;
        this.contentHash = 0L;
        this.hashDirty = true;
        this.meshDirty = true;
    }

    private VoxelSection(long key, long[] voxels, int nonEmptyCount, long contentHash, boolean hashDirty) {
        this.key = key;
        this.voxels = voxels;
        this.nonEmptyCount = nonEmptyCount;
        this.contentHash = contentHash;
        this.hashDirty = hashDirty;
        this.meshDirty = true;
    }

    public static VoxelSection fromRawArray(long key, long[] rawVoxels) {
        if (rawVoxels.length != VOLUME) {
            throw new IllegalArgumentException("Expected " + VOLUME + " voxels, got " + rawVoxels.length);
        }
        long[] copy = Arrays.copyOf(rawVoxels, VOLUME);
        int count = 0;
        for (long v : copy) {
            if (!PackedVoxel.isAir(v)) {
                count++;
            }
        }
        return new VoxelSection(key, copy, count, 0L, true);
    }

    public static int index(int x, int y, int z) {
        return ((y & 31) << 10) | ((z & 31) << 5) | (x & 31);
    }

    public static int unpackX(int index) {
        return index & 31;
    }

    public static int unpackZ(int index) {
        return (index >>> 5) & 31;
    }

    public static int unpackY(int index) {
        return (index >>> 10) & 31;
    }

    public long key() {
        return key;
    }

    public long get(int x, int y, int z) {
        return voxels[index(x, y, z)];
    }

    public long getByIndex(int idx) {
        return voxels[idx];
    }

    /**
     * Sets a voxel at local coordinates {@code (x, y, z)} in {@code [0..31]}.
     *
     * @return {@code true} if the voxel value changed.
     */
    public boolean set(int x, int y, int z, long newVoxel) {
        return setByIndex(index(x, y, z), newVoxel);
    }

    public boolean setByIndex(int idx, long newVoxel) {
        long prev = voxels[idx];
        if (prev == newVoxel) {
            return false;
        }
        boolean wasAir = PackedVoxel.isAir(prev);
        boolean nowAir = PackedVoxel.isAir(newVoxel);
        if (wasAir && !nowAir) {
            nonEmptyCount++;
        } else if (!wasAir && nowAir) {
            nonEmptyCount--;
        }
        voxels[idx] = newVoxel;
        hashDirty = true;
        meshDirty = true;
        return true;
    }

    public void fillBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, long voxel) {
        int x0 = Math.max(0, minX);
        int y0 = Math.max(0, minY);
        int z0 = Math.max(0, minZ);
        int x1 = Math.min(SIZE - 1, maxX);
        int y1 = Math.min(SIZE - 1, maxY);
        int z1 = Math.min(SIZE - 1, maxZ);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                int rowBase = (y << 10) | (z << 5);
                for (int x = x0; x <= x1; x++) {
                    setByIndex(rowBase | x, voxel);
                }
            }
        }
    }

    public boolean isEmpty() {
        return nonEmptyCount == 0;
    }

    public int nonEmptyCount() {
        return nonEmptyCount;
    }

    public long contentHash() {
        if (hashDirty) {
            contentHash = XXHash64.hashLongs(voxels, 0, VOLUME, key ^ XXHash64.DEFAULT_SEED);
            hashDirty = false;
        }
        return contentHash;
    }

    public boolean isMeshDirty() {
        return meshDirty;
    }

    public void clearMeshDirty() {
        this.meshDirty = false;
    }

    public void markMeshDirty() {
        this.meshDirty = true;
    }

    public long[] rawVoxelsUnsafe() {
        return voxels;
    }

    public VoxelSection copySnapshot() {
        long hash = contentHash();
        return new VoxelSection(key, Arrays.copyOf(voxels, VOLUME), nonEmptyCount, hash, false);
    }
}
