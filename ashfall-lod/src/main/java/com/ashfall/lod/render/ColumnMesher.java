package com.ashfall.lod.render;

import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.world.LodVoxel;
import com.ashfall.lod.world.LodWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Builds the visible faces of a column of voxel sections and joins equal neighbours into larger rectangles.
 *
 * <p>Layout of a quad, two ints:
 * <pre>
 * first:  x 5 | z 5 | y 5 | size along a - 1, 5 | size along b - 1, 5 | face 3 | biome bits 8..11, 4
 * second: model 16 | block light 4 | sky light 4 | biome bits 0..7, 8
 * </pre>
 */
final class ColumnMesher {

    private static final int S = SectionKey.SECTION_SIZE;
    /** Edge length of the working area: the section and one voxel around it. */
    private static final int P = S + 2;
    private static final int STEP_X = 1;
    private static final int STEP_Z = P;
    private static final int STEP_Y = P * P;
    private static final int[] TOWARDS = {STEP_Y, -STEP_Y, STEP_Z, -STEP_Z, STEP_X, -STEP_X};
    /** Stands for the ground below the world, whose faces nobody can see. */
    private static final long BELOW_WORLD = -1L;
    private static final long MERGE_PRESENT = 1L << 63;

    private static final class Workspace {
        final long[] voxels = new long[P * P * P];
        final long[] slice = new long[S * S];
        final int[][] quads = new int[ColumnMesh.GROUPS][512];
        final int[] counts = new int[ColumnMesh.GROUPS];
        int[] all = new int[8192];
        int allCount;
    }

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private final LodWorld world;
    private final BlockTable blocks;

    ColumnMesher(LodWorld world, BlockTable blocks) {
        this.world = world;
        this.blocks = blocks;
    }

    ColumnMesh build(int level, int x, int z) {
        Workspace work = WORKSPACE.get();
        work.allCount = 0;
        List<ColumnMesh.Section> sections = new ArrayList<>();
        long present = world.columnBlocks(level, x, z);
        int base = world.baseSectionY(level);
        while (present != 0) {
            int bit = Long.numberOfTrailingZeros(present);
            present &= present - 1;
            int first = work.allCount;
            buildSection(level, x, base + bit, z, bit == 0, work);
            if (work.allCount > first) {
                sections.add(new ColumnMesh.Section(base + bit, first, work.counts.clone()));
            }
        }
        return new ColumnMesh(Arrays.copyOf(work.all, work.allCount * 2), work.allCount, sections.toArray(ColumnMesh.Section[]::new));
    }

    private static int at(int x, int y, int z) {
        return (y + 1) * STEP_Y + (z + 1) * STEP_Z + x + 1;
    }

    private void load(int level, int x, int y, int z, boolean lowest, long[] out) {
        world.copyBox(SectionKey.pack(level, x, y, z), 0, 0, 0, S, S, S, out, at(0, 0, 0), STEP_Y, STEP_Z);
        world.copyBox(SectionKey.pack(level, x, y + 1, z), 0, 0, 0, S, 1, S, out, at(0, S, 0), STEP_Y, STEP_Z);
        world.copyBox(SectionKey.pack(level, x - 1, y, z), S - 1, 0, 0, 1, S, S, out, at(-1, 0, 0), STEP_Y, STEP_Z);
        world.copyBox(SectionKey.pack(level, x + 1, y, z), 0, 0, 0, 1, S, S, out, at(S, 0, 0), STEP_Y, STEP_Z);
        world.copyBox(SectionKey.pack(level, x, y, z - 1), 0, 0, S - 1, S, S, 1, out, at(0, 0, -1), STEP_Y, STEP_Z);
        world.copyBox(SectionKey.pack(level, x, y, z + 1), 0, 0, 0, S, S, 1, out, at(0, 0, S), STEP_Y, STEP_Z);
        if (lowest) {
            for (int row = 0; row < S; row++) {
                Arrays.fill(out, at(0, -1, row), at(0, -1, row) + S, BELOW_WORLD);
            }
        } else {
            world.copyBox(SectionKey.pack(level, x, y - 1, z), 0, S - 1, 0, S, 1, S, out, at(0, -1, 0), STEP_Y, STEP_Z);
        }
    }

    private void buildSection(int level, int x, int y, int z, boolean lowest, Workspace work) {
        long[] voxels = work.voxels;
        load(level, x, y, z, lowest, voxels);
        Arrays.fill(work.counts, 0);
        // Caves are only kept close by. Further away nobody can look into them, and they would be most of the geometry.
        boolean skipUnlit = level > 0 && world.hasSkyLight();
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            for (int depth = 0; depth < S; depth++) {
                if (fillSlice(voxels, face, depth, skipUnlit, work.slice)) {
                    mergeSlice(work, face, depth);
                }
            }
        }
        int total = 0;
        for (int count : work.counts) {
            total += count;
        }
        int needed = (work.allCount + total) * 2;
        if (needed > work.all.length) {
            work.all = Arrays.copyOf(work.all, Math.max(needed, work.all.length * 2));
        }
        for (int group = 0; group < work.counts.length; group++) {
            System.arraycopy(work.quads[group], 0, work.all, work.allCount * 2, work.counts[group] * 2);
            work.allCount += work.counts[group];
        }
    }

    /** Writes what has to be drawn on each voxel of a slice, 0 for nothing. */
    private boolean fillSlice(long[] voxels, int face, int depth, boolean skipUnlit, long[] out) {
        int towards = TOWARDS[face];
        boolean vertical = face <= BlockFaces.DOWN;
        boolean border = !vertical && depth == (BlockFaces.positive(face) ? S - 1 : 0);
        int start;
        int stepA;
        int stepB;
        switch (BlockFaces.axisNormal(face)) {
            case 1 -> {
                start = at(0, depth, 0);
                stepA = STEP_X;
                stepB = STEP_Z;
            }
            case 2 -> {
                start = at(0, 0, depth);
                stepA = STEP_X;
                stepB = STEP_Y;
            }
            default -> {
                start = at(depth, 0, 0);
                stepA = STEP_Z;
                stepB = STEP_Y;
            }
        }
        boolean any = false;
        int i = 0;
        for (int b = 0; b < S; b++) {
            int index = start + b * stepB;
            for (int a = 0; a < S; a++, i++, index += stepA) {
                long quad = look(voxels, index, face, towards, border, vertical ? S : b, skipUnlit);
                out[i] = quad;
                any |= quad != 0;
            }
        }
        return any;
    }

    /** @return merge key of the face: layer 2 | light 8 | biome 12 | model 16, or 0 when it is hidden */
    private long look(long[] voxels, int index, int face, int towards, boolean border, int height, boolean skipUnlit) {
        long voxel = voxels[index];
        long next = voxels[index + towards];
        int model = LodVoxel.model(voxel);
        if (model == 0 && !(skipUnlit && LodVoxel.skyLight(voxel) == 0)) {
            return 0;
        }
        int nextModel = next == BELOW_WORLD ? 0 : LodVoxel.model(next);
        BakedBlock block = model != 0 ? blocks.get(model) : BakedBlock.NOTHING;
        BakedBlock nextBlock = nextModel != 0 ? blocks.get(nextModel) : BakedBlock.NOTHING;
        if (skipUnlit && (model == 0 || block.fluid() != 0) && LodVoxel.skyLight(voxel) == 0) {
            // The end of the daylight inside a cave or deep water: close it with a dark lid.
            boolean lit = next != BELOW_WORLD && !nextBlock.occludes() && LodVoxel.skyLight(next) > 0;
            return lit ? MERGE_PRESENT : 0;
        }
        BakedBlock.Face look = block.faces()[face];
        if (look == null) {
            return 0;
        }
        int light;
        if (next == BELOW_WORLD) {
            return 0;
        } else if (nextBlock.occludes()) {
            boolean covered = look.inset() == 0 || block.fluid() != 0;
            if (covered) {
                // Neighbouring columns may be drawn at another detail level. A short skirt below the surface hides the gap.
                light = border && block.occludes() ? skirtLight(voxels, index, height) : -1;
                if (light < 0) {
                    return 0;
                }
            } else {
                light = LodVoxel.light(voxel);
            }
        } else if (block.mergesSelf() && (nextModel == model || block.fluid() != 0 && nextBlock.fluid() == block.fluid())) {
            return 0;
        } else {
            light = LodVoxel.light(next);
        }
        if (skipUnlit && light >> 4 == 0) {
            return 0;
        }
        if (!world.hasSkyLight()) {
            light &= 15;
        }
        if (look.emission() > (light & 15)) {
            light = light & 0xF0 | look.emission();
        }
        int biome = look.tint() != 0 ? LodVoxel.biome(voxel) : 0;
        return MERGE_PRESENT | (long) look.layer() << 36 | (long) light << 28 | (long) biome << 16 | model;
    }

    private int skirtLight(long[] voxels, int index, int height) {
        for (int up = 1; up <= 2 && height + up <= S; up++) {
            long above = voxels[index + up * STEP_Y];
            int model = LodVoxel.model(above);
            if (model == 0 || !blocks.get(model).occludes()) {
                return LodVoxel.light(above);
            }
        }
        return -1;
    }

    private static void mergeSlice(Workspace work, int face, int depth) {
        long[] slice = work.slice;
        for (int b = 0; b < S; b++) {
            for (int a = 0; a < S; a++) {
                long key = slice[b * S + a];
                if (key == 0) {
                    continue;
                }
                int width = 1;
                while (a + width < S && slice[b * S + a + width] == key) {
                    width++;
                }
                int height = 1;
                grow:
                while (b + height < S) {
                    int row = (b + height) * S + a;
                    for (int i = 0; i < width; i++) {
                        if (slice[row + i] != key) {
                            break grow;
                        }
                    }
                    height++;
                }
                for (int i = 0; i < height; i++) {
                    int row = (b + i) * S + a;
                    Arrays.fill(slice, row, row + width, 0L);
                }
                add(work, face, depth, a, b, width, height, key);
                a += width - 1;
            }
        }
    }

    private static void add(Workspace work, int face, int depth, int a, int b, int width, int height, long key) {
        int x;
        int y;
        int z;
        switch (BlockFaces.axisNormal(face)) {
            case 1 -> {
                x = a;
                y = depth;
                z = b;
            }
            case 2 -> {
                x = a;
                y = b;
                z = depth;
            }
            default -> {
                x = depth;
                y = b;
                z = a;
            }
        }
        int layer = (int) (key >>> 36) & 3;
        int light = (int) (key >>> 28) & 255;
        int biome = (int) (key >>> 16) & 0xFFF;
        int model = (int) key & 0xFFFF;
        int group = layer == BlockFaces.LAYER_TRANSLUCENT ? ColumnMesh.TRANSLUCENT_GROUP : layer * BlockFaces.COUNT + face;
        int at = work.counts[group]++ * 2;
        if (at + 2 > work.quads[group].length) {
            work.quads[group] = Arrays.copyOf(work.quads[group], work.quads[group].length * 2);
        }
        work.quads[group][at] = x | z << 5 | y << 10 | width - 1 << 15 | height - 1 << 20 | face << 25 | biome >> 8 << 28;
        work.quads[group][at + 1] = model | light << 16 | (biome & 255) << 24;
    }
}
