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
 * and one byte: how many of the blocks around each corner darken it, 0..3, two bits per corner in the order (low a, low b),
 * (high a, low b), (low a, high b), (high a, high b). In {@link #FAR} meshes it is the average along a, in quarters of a block:
 * 0..12 at low b in the lower four bits, and at high b in the upper four.
 */
final class ColumnMesher implements MeshBuilder {

    private static final int S = SectionKey.SECTION_SIZE;
    /** Edge length of the working area: the section and one voxel around it. */
    private static final int P = S + 2;
    private static final int STEP_X = 1;
    private static final int STEP_Z = P;
    private static final int STEP_Y = P * P;
    private static final int[] TOWARDS = {STEP_Y, -STEP_Y, STEP_Z, -STEP_Z, STEP_X, -STEP_X};
    /** Stands for the ground below the world, whose faces nobody can see. */
    private static final int GROUND = ColumnMesh.GROUND_CELLS;
    private static final long BELOW_WORLD = -1L;
    private static final long MERGE_PRESENT = 1L << 63;
    private static final int CORNERS_SHIFT = 40;
    /** How much darker a corner gets for each block next to it. In the game a full block has a brightness of 0.2, one of four. */
    static final float CORNER_DARKNESS = 0.2f;
    /** In place of a layer: the border of a fluid surface, see {@link ColumnMesh#FLUID_SKIRTS}. */
    private static final int FLUID_SKIRT = 3;
    /** In place of a layer, see {@link ColumnMesh#DARK_SKIRTS}. */
    private static final int DARK_SKIRT = 4;
    private static final long DARK_WALL = MERGE_PRESENT | (long) DARK_SKIRT << 36;

    /**
     * Mark in the working area on what lies in a lake or sea below the reach of daylight. The game draws the ground there, and
     * through the surface one can look down to it, so it is no cave.
     */
    private static final long DEEP_WATER = 1L << 40;
    /** The same mark next to light. */
    private static final int DEEP = 1 << 8;

    private static final class Workspace {
        final long[] voxels = new long[P * P * P];
        final long[] slice = new long[S * S];
        final int[][] quads = new int[ColumnMesh.GROUPS][512];
        final byte[][] corners = new byte[ColumnMesh.GROUPS][256];
        final int[] counts = new int[ColumnMesh.GROUPS];
        long[] order = new long[1024];
        int[] all = new int[8192];
        byte[] allCorners = new byte[4096];
        int allCount;
        /** Of the quads of the current section, in voxels. */
        int bottom;
        int top;
        /** By {@link BlockFaces} number. */
        final int[] around = new int[BlockFaces.COUNT];
        /** Places of blocks that look different next to certain neighbours, and how they look. */
        int[] special = new int[512];
        int specialCount;
        /** Whether the lowest layer of the section above lies in deep water. */
        final boolean[] deepAbove = new boolean[P * P];
    }

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private final LodWorld world;
    private final BlockTable blocks;
    private final int seaLevel;

    ColumnMesher(LodWorld world, BlockTable blocks, int seaLevel) {
        this.seaLevel = seaLevel;
        this.world = world;
        this.blocks = blocks;
    }

    @Override
    public ColumnMesh build(int level, int x, int z, int variant) {
        Workspace work = WORKSPACE.get();
        work.allCount = 0;
        short[] ground = new short[GROUND * GROUND];
        Arrays.fill(ground, Horizon.NO_GROUND);
        List<ColumnMesh.Section> sections = new ArrayList<>();
        long present = world.columnBlocks(level, x, z);
        // The ground only reaches up to the first missing section, because that is open air.
        int grounded = Long.numberOfTrailingZeros(~present);
        int base = world.baseSectionY(level);
        int above = -1;
        // Downwards, because daylight and the view into water come from above.
        while (present != 0) {
            int bit = 63 - Long.numberOfLeadingZeros(present);
            present &= ~(1L << bit);
            if (above != bit + 1) {
                Arrays.fill(work.deepAbove, false);
            }
            above = bit;
            int first = work.allCount;
            buildSection(level, x, base + bit, z, bit == 0, variant, work);
            int bottom = (base + bit) * S << level;
            if (bit < grounded) {
                raiseGround(work, bottom, level, ground);
            }
            if (work.allCount > first) {
                sections.add(new ColumnMesh.Section(base + bit, first, bottom + (work.bottom << level), bottom + (work.top << level), work.counts.clone(), null));
            }
        }
        return new ColumnMesh(Arrays.copyOf(work.all, work.allCount * 2), Arrays.copyOf(work.allCorners, work.allCount), work.allCount,
                sections.reversed().toArray(ColumnMesh.Section[]::new), ground);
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
            for (int row = -1; row <= S; row++) {
                Arrays.fill(out, at(-1, -1, row), at(-1, -1, row) + P, BELOW_WORLD);
            }
        } else {
            world.copyBox(SectionKey.pack(level, x, y - 1, z), 0, S - 1, 0, S, 1, S, out, at(0, -1, 0), STEP_Y, STEP_Z);
        }
        // The edges and corners of the working area only matter for the darkness of corners.
        for (int dy = lowest ? 0 : -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) < 2) {
                        continue;
                    }
                    world.copyBox(SectionKey.pack(level, x + dx, y + dy, z + dz), dx < 0 ? S - 1 : 0, dy < 0 ? S - 1 : 0, dz < 0 ? S - 1 : 0,
                            dx == 0 ? S : 1, dy == 0 ? S : 1, dz == 0 ? S : 1, out,
                            at(dx < 0 ? -1 : dx * S, dy < 0 ? -1 : dy * S, dz < 0 ? -1 : dz * S), STEP_Y, STEP_Z);
                }
            }
        }
    }

    /** Gives blocks that reach out to their neighbours the look they have next to these. */
    private void join(Workspace work, boolean finest) {
        long[] voxels = work.voxels;
        work.specialCount = 0;
        int last = 0;
        BakedBlock block = BakedBlock.NOTHING;
        for (int y = 0; y < S; y++) {
            for (int z = -1; z <= S; z++) {
                int row = at(-1, y, z);
                for (int i = row; i < row + P; i++) {
                    int model = LodVoxel.model(voxels[i]);
                    if (model == 0) {
                        continue;
                    }
                    if (model != last) {
                        last = model;
                        block = blocks.get(model);
                    }
                    if (block.joins()) {
                        if (z >= 0 && z < S && i > row && i < row + P - 1) {
                            for (int face = 0; face < BlockFaces.COUNT; face++) {
                                long next = voxels[i + TOWARDS[face]];
                                work.around[face] = next == BELOW_WORLD ? 0 : LodVoxel.model(next);
                            }
                            addSpecial(work, i, blocks.joined(model, work.around, !finest));
                        }
                    } else if (finest && block.wide()) {
                        // In coarser levels the block is drawn so large that it is as wide as the real one.
                        int x = i - row - 1;
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                boolean inside = x + dx >= 0 && x + dx < S && z + dz >= 0 && z + dz < S;
                                int beside = i + dx * STEP_X + dz * STEP_Z;
                                if ((dx != 0 || dz != 0) && inside && LodVoxel.model(voxels[beside]) == 0) {
                                    addSpecial(work, beside, blocks.beside(model, dx, dz));
                                }
                            }
                        }
                    }
                }
            }
        }
        // Only now, so that every block was asked for its neighbours as they are.
        for (int i = 0; i < work.specialCount; i += 2) {
            int place = work.special[i];
            voxels[place] = voxels[place] & ~0xFFFFL | work.special[i + 1];
        }
    }

    private static void addSpecial(Workspace work, int place, int model) {
        if (work.specialCount == work.special.length) {
            work.special = Arrays.copyOf(work.special, work.special.length * 2);
        }
        work.special[work.specialCount++] = place;
        work.special[work.specialCount++] = model;
    }

    /** Sets {@link #DEEP_WATER}, from the lit water downwards. */
    private void markDeepWater(Workspace work) {
        long[] voxels = work.voxels;
        int top = at(-1, S, -1);
        for (int i = 0; i < P * P; i++) {
            if (work.deepAbove[i] && voxels[top + i] != BELOW_WORLD) {
                voxels[top + i] |= DEEP_WATER;
            }
        }
        for (int i = top - 1; i >= 0; i--) {
            long voxel = voxels[i];
            int model = LodVoxel.model(voxel);
            if (model == 0 || voxel == BELOW_WORLD || LodVoxel.skyLight(voxel) > 0) {
                continue;
            }
            long over = voxels[i + STEP_Y];
            BakedBlock block = blocks.get(model);
            if (block.occludes()) {
                continue;
            }
            if ((over & DEEP_WATER) == 0) {
                int overModel = LodVoxel.model(over);
                if (overModel == 0 || LodVoxel.skyLight(over) == 0) {
                    continue;
                }
                BakedBlock overBlock = blocks.get(overModel);
                // Plants and corals in the water are not water themselves.
                if (overBlock.occludes() || overBlock.fluid() == 0 && block.fluid() == 0) {
                    continue;
                }
            }
            voxels[i] = voxel | DEEP_WATER;
        }
        int lowest = at(-1, 0, -1);
        for (int i = 0; i < P * P; i++) {
            work.deepAbove[i] = (voxels[lowest + i] & DEEP_WATER) != 0;
        }
    }

    private static boolean isDeep(long voxel) {
        return voxel != BELOW_WORLD && (voxel & DEEP_WATER) != 0;
    }

    /**
     * Finds how far up the ground of each part goes: to the lowest place that daylight reaches, or the bottom of the water. What
     * lies below is solid or a dark cave, so nobody looks through it. Under an arch or a floating island there is daylight, so
     * these hide nothing.
     *
     * @param ground what was found in the sections above, still correct where this one is solid
     */
    private void raiseGround(Workspace work, int bottom, int level, short[] ground) {
        int edge = S / GROUND;
        for (int cell = 0; cell < GROUND * GROUND; cell++) {
            int left = cell % GROUND * edge;
            int back = cell / GROUND * edge;
            int y = 0;
            search:
            for (; y < S; y++) {
                for (int z = back; z < back + edge; z++) {
                    int row = at(left, y, z);
                    for (int i = row; i < row + edge; i++) {
                        long voxel = work.voxels[i];
                        int model = LodVoxel.model(voxel);
                        if (isDeep(voxel) || LodVoxel.skyLight(voxel) > 0 && (model == 0 || !blocks.get(model).occludes())) {
                            break search;
                        }
                    }
                }
            }
            if (y < S || ground[cell] == Horizon.NO_GROUND) {
                ground[cell] = (short) (bottom + (y << level));
            }
        }
    }

    private void buildSection(int level, int x, int y, int z, boolean lowest, int variant, Workspace work) {
        long[] voxels = work.voxels;
        load(level, x, y, z, lowest, voxels);
        join(work, level == 0);
        if (world.hasSkyLight()) {
            markDeepWater(work);
        }
        Arrays.fill(work.counts, 0);
        work.bottom = S;
        work.top = 0;
        // From outside nobody can look into caves, and they would be most of the geometry.
        boolean skipUnlit = (level > 0 || (variant & CAVES) == 0) && world.hasSkyLight();
        boolean far = (variant & FAR) != 0;
        int seaRow = Math.floorDiv(seaLevel - 1, 1 << level) - y * S;
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            for (int depth = 0; depth < S; depth++) {
                if (fillSlice(voxels, face, depth, seaRow, skipUnlit, work.slice)) {
                    if (far) {
                        levelCorners(work.slice, face <= BlockFaces.DOWN);
                    }
                    mergeSlice(work, face, depth, far);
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
            work.allCorners = Arrays.copyOf(work.allCorners, work.all.length / 2);
        }
        for (int group = 0; group < work.counts.length; group++) {
            if (group < ColumnMesh.TRANSLUCENT_GROUP) {
                collectSorted(work, group);
                continue;
            }
            System.arraycopy(work.quads[group], 0, work.all, work.allCount * 2, work.counts[group] * 2);
            System.arraycopy(work.corners[group], 0, work.allCorners, work.allCount, work.counts[group]);
            work.allCount += work.counts[group];
        }
    }

    /** Appends the quads of a group so that neighbours follow each other, see {@link Clusters}. */
    private static void collectSorted(Workspace work, int group) {
        int count = work.counts[group];
        if (work.order.length < count) {
            work.order = new long[Math.max(count, work.order.length * 2)];
        }
        int[] quads = work.quads[group];
        for (int i = 0; i < count; i++) {
            int first = quads[i * 2];
            work.order[i] = (long) PackMesher.near(first & 31, first >> 10 & 31, first >> 5 & 31, (first >> 15 & 31) + 1, (first >> 20 & 31) + 1,
                    first >> 25 & 7) << 32 | i;
        }
        Arrays.sort(work.order, 0, count);
        for (int i = 0; i < count; i++) {
            int from = (int) work.order[i];
            int to = work.allCount++;
            work.all[to * 2] = quads[from * 2];
            work.all[to * 2 + 1] = quads[from * 2 + 1];
            work.allCorners[to] = work.corners[group][from];
        }
    }

    /** Writes what has to be drawn on each voxel of a slice, 0 for nothing. */
    private boolean fillSlice(long[] voxels, int face, int depth, int seaRow, boolean skipUnlit, long[] out) {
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
                long quad = look(voxels, index, face, towards, stepA, stepB, border, vertical ? S : b, seaRow, skipUnlit);
                out[i] = quad;
                any |= quad != 0;
            }
        }
        return any;
    }

    /** @return merge key of the face: corners 8 at bit 40 | layer 3 | light 8 | biome 12 | model 16, or 0 when it is hidden */
    private long look(long[] voxels, int index, int face, int towards, int stepA, int stepB, boolean border, int height, int seaRow,
            boolean skipUnlit) {
        long voxel = voxels[index];
        long next = voxels[index + towards];
        int model = LodVoxel.model(voxel);
        if (model == 0 && !(skipUnlit && LodVoxel.skyLight(voxel) == 0)) {
            return 0;
        }
        int nextModel = next == BELOW_WORLD ? 0 : LodVoxel.model(next);
        BakedBlock block = model != 0 ? blocks.get(model) : BakedBlock.NOTHING;
        BakedBlock nextBlock = nextModel != 0 ? blocks.get(nextModel) : BakedBlock.NOTHING;
        if (skipUnlit && (model == 0 || block.fluid() != 0) && LodVoxel.skyLight(voxel) == 0 && !isDeep(voxel)) {
            // The end of the daylight inside a cave: close it with a dark lid.
            boolean lit = next != BELOW_WORLD && !nextBlock.occludes() && (LodVoxel.skyLight(next) > 0 || isDeep(next));
            return lit ? MERGE_PRESENT : border ? DARK_WALL : 0;
        }
        BakedBlock.Face look = block.faces()[face];
        if (look == null) {
            return 0;
        }
        int light;
        int layer = look.layer();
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
                light = lightOf(voxel);
            }
        } else if (block.mergesSelf() && (nextModel == model || block.fluid() != 0 && nextBlock.fluid() == block.fluid())) {
            // The sea has the same height at every detail level, see lod_terrain.vsh.
            if (!border || height == seaRow || block.fluid() == 0 || layer != BlockFaces.LAYER_TRANSLUCENT) {
                return 0;
            }
            long above = voxels[index + STEP_Y];
            if (LodVoxel.model(above) != 0 && blocks.get(LodVoxel.model(above)).fluid() != 0) {
                return 0;
            }
            light = lightOf(above);
            layer = FLUID_SKIRT;
        } else {
            light = lightOf(next);
        }
        if (skipUnlit && light >> 4 == 0) {
            return border && !nextBlock.occludes() ? DARK_WALL : 0;
        }
        light &= 0xFF;
        if (!world.hasSkyLight()) {
            light &= 15;
        }
        if (look.emission() > (light & 15)) {
            light = light & 0xF0 | look.emission();
        }
        int biome = look.tint() != 0 ? LodVoxel.biome(voxel) : 0;
        long corners = block.darkened() && !nextBlock.occludes() ? corners(voxels, look.inset() == 0 ? index + towards : index, stepA, stepB) : 0;
        return MERGE_PRESENT | corners << CORNERS_SHIFT | (long) layer << 36 | (long) light << 28 | (long) biome << 16 | model;
    }

    /**
     * Counts the blocks that darken each corner of a face, by the rule of the game's smooth lighting.
     *
     * @param front the voxel in front of the face
     */
    private long corners(long[] voxels, int front, int stepA, int stepB) {
        int center = darkens(voxels[front]);
        int lowA = darkens(voxels[front - stepA]);
        int highA = darkens(voxels[front + stepA]);
        int lowB = darkens(voxels[front - stepB]);
        int highB = darkens(voxels[front + stepB]);
        return corner(center, lowA, lowB, darkens(voxels[front - stepA - stepB]))
                | corner(center, highA, lowB, darkens(voxels[front + stepA - stepB])) << 2
                | corner(center, lowA, highB, darkens(voxels[front - stepA + stepB])) << 4
                | corner(center, highA, highB, darkens(voxels[front + stepA + stepB])) << 6;
    }

    /** @return how many blocks darken a corner, 0..3. Each argument is 1 for a block that does, else 0. */
    static long corner(int center, int sideA, int sideB, int diagonal) {
        // Two sides hide what is behind them.
        return Math.min(3, center + (sideA + sideB == 2 ? 3 : sideA + sideB + diagonal));
    }

    private int darkens(long voxel) {
        int model = voxel == BELOW_WORLD ? 0 : LodVoxel.model(voxel);
        return model != 0 && blocks.get(model).darkens() ? 1 : 0;
    }

    private int skirtLight(long[] voxels, int index, int height) {
        for (int up = 1; up <= 2 && height + up <= S; up++) {
            long above = voxels[index + up * STEP_Y];
            int model = LodVoxel.model(above);
            if (model == 0 || !blocks.get(model).occludes()) {
                return lightOf(above);
            }
        }
        return -1;
    }

    /** @return block light 4 | sky light 4 | {@link #DEEP}. Without the first four bits it is 0 in the dark of caves only */
    private static int lightOf(long voxel) {
        return LodVoxel.light(voxel) | (isDeep(voxel) ? DEEP : 0);
    }

    /** Levels out the darkness along the first axis, or along both, so that faces with the same average can be joined. */
    static void levelCorners(long[] slice, boolean both) {
        for (int i = 0; i < slice.length; i++) {
            long corners = slice[i] >>> CORNERS_SHIFT & 0xFF;
            if (corners != 0) {
                long low = (corners & 3) + (corners >> 2 & 3);
                long high = (corners >> 4 & 3) + (corners >> 6);
                long level = both ? (low + high) * 0x11 : low * 2 | high * 2 << 4;
                slice[i] = slice[i] & ~(0xFFL << CORNERS_SHIFT) | level << CORNERS_SHIFT;
            }
        }
    }

    private static void mergeSlice(Workspace work, int face, int depth, boolean far) {
        long[] slice = work.slice;
        for (int b = 0; b < S; b++) {
            for (int a = 0; a < S; a++) {
                long key = slice[b * S + a];
                if (key == 0) {
                    continue;
                }
                // Faces with a darker side can only be joined along that side.
                int corners = (int) (key >>> CORNERS_SHIFT) & 0xFF;
                boolean sameAlongA = far || (corners & 0x33) == (corners >> 2 & 0x33);
                boolean sameAlongB = !(far && face > BlockFaces.DOWN) && (corners & 0x0F) == corners >> 4;
                int width = 1;
                while (sameAlongA && a + width < S && slice[b * S + a + width] == key) {
                    width++;
                }
                int height = 1;
                grow:
                while (sameAlongB && b + height < S) {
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
        work.bottom = Math.min(work.bottom, y);
        work.top = Math.max(work.top, face <= BlockFaces.DOWN ? y + 1 : y + height);
        int layer = (int) (key >>> 36) & 7;
        int light = (int) (key >>> 28) & 255;
        int biome = (int) (key >>> 16) & 0xFFF;
        int model = (int) key & 0xFFFF;
        int group = switch (layer) {
            case FLUID_SKIRT -> ColumnMesh.FLUID_SKIRTS + face - BlockFaces.SOUTH;
            case DARK_SKIRT -> ColumnMesh.DARK_SKIRTS + face - BlockFaces.SOUTH;
            case BlockFaces.LAYER_TRANSLUCENT -> ColumnMesh.TRANSLUCENT_GROUP;
            default -> layer * BlockFaces.COUNT + face;
        };
        int at = work.counts[group]++ * 2;
        if (at + 2 > work.quads[group].length) {
            work.quads[group] = Arrays.copyOf(work.quads[group], work.quads[group].length * 2);
            work.corners[group] = Arrays.copyOf(work.corners[group], work.quads[group].length / 2);
        }
        work.quads[group][at] = x | z << 5 | y << 10 | width - 1 << 15 | height - 1 << 20 | face << 25 | biome >> 8 << 28;
        work.corners[group][at / 2] = (byte) (key >>> CORNERS_SHIFT);
        work.quads[group][at + 1] = model | light << 16 | (biome & 255) << 24;
    }
}
