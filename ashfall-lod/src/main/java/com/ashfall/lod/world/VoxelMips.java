package com.ashfall.lod.world;

/**
 * Merges 2x2x2 voxels into one voxel of the next coarser level.
 *
 * <p>The coarse voxel is solid as soon as two of the eight are, so terrain keeps its height and thin walls survive. Its
 * block is the one seen most often from above, which keeps grass, snow and water colours right at a distance.
 */
final class VoxelMips {

    private static final int S = LodSection.SIZE;

    private VoxelMips() {}

    /**
     * @param child   all voxels of the finer section
     * @param out     receives 16x16x16 merged voxels, y slowest, x fastest
     * @param scratch at least 8 longs
     */
    static void reduce(long[] child, long[] out, LodPalette palette, long[] scratch) {
        int target = 0;
        for (int y = 0; y < S; y += 2) {
            for (int z = 0; z < S; z += 2) {
                for (int x = 0; x < S; x += 2) {
                    int base = LodSection.index(x, y, z);
                    long first = child[base];
                    boolean same = true;
                    for (int i = 0; i < 8; i++) {
                        // Columns first: 2 * column + (0 = lower, 1 = upper)
                        long voxel = child[base + (i >> 1 & 1) + (i >> 2) * S + (i & 1) * S * S];
                        scratch[i] = voxel;
                        same &= voxel == first;
                    }
                    out[target++] = same ? first : merge(scratch, palette);
                }
            }
        }
    }

    static long merge(long[] voxels, LodPalette palette) {
        int solid = 0;
        int filled = 0;
        int open = 0;
        int block = 0;
        int sky = 0;
        for (int i = 0; i < 8; i++) {
            long voxel = voxels[i];
            byte kind = palette.kind(LodVoxel.model(voxel));
            if (kind != VoxelKind.AIR) {
                filled++;
                if (kind != VoxelKind.DECORATION) {
                    solid++;
                }
            }
            if (kind != VoxelKind.OPAQUE) {
                open++;
                block += LodVoxel.blockLight(voxel);
                sky += LodVoxel.skyLight(voxel);
            }
        }
        if (open > 0) {
            block = (block + open / 2) / open;
            sky = (sky + open / 2) / open;
        }
        boolean keepSolid = solid >= 2;
        if (!keepSolid && filled < 3) {
            return LodVoxel.air(block, sky);
        }
        long best = 0;
        int bestVotes = 0;
        for (int column = 0; column < 4; column++) {
            long top = top(voxels, column, keepSolid, palette);
            if (LodVoxel.model(top) == 0) {
                continue;
            }
            int votes = 0;
            for (int other = 0; other < 4; other++) {
                if (LodVoxel.model(top(voxels, other, keepSolid, palette)) == LodVoxel.model(top)) {
                    votes++;
                }
            }
            if (votes > bestVotes) {
                bestVotes = votes;
                best = top;
            }
        }
        int model = LodVoxel.model(best);
        int biome = LodVoxel.biome(best);
        return palette.kind(model) == VoxelKind.OPAQUE
                ? LodVoxel.opaque(model, biome)
                : LodVoxel.lit(model, biome, block, sky);
    }

    private static long top(long[] voxels, int column, boolean solidOnly, LodPalette palette) {
        for (int half = 1; half >= 0; half--) {
            long voxel = voxels[column << 1 | half];
            byte kind = palette.kind(LodVoxel.model(voxel));
            if (kind != VoxelKind.AIR && !(solidOnly && kind == VoxelKind.DECORATION)) {
                return voxel;
            }
        }
        return LodVoxel.OPEN_AIR;
    }
}
