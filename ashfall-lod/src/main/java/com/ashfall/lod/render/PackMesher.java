package com.ashfall.lod.render;

import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.world.LodPalette;
import com.ashfall.lod.world.LodVoxel;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Builds meshes that the terrain shaders of shader packs understand.
 *
 * <p>Such a shader knows nothing about the compact quads of {@link ColumnMesher}: it wants four complete vertices per quad
 * in the attributes of the game, cannot repeat a block picture across a rectangle, and cannot leave out what the game
 * draws itself. So the rectangles are cut into single block faces again, and the faces are sorted into cells of 16 blocks
 * that can be left out one by one.
 *
 * <p>In {@link MeshBuilder#FAR} meshes a voxel is so small on screen that a picture on it could not be told from its average
 * colour. There flat rectangles stay whole, in that colour. Upright ones stay whole along their width, with the picture
 * stretched over it, because the grass on top of a block can still be seen. There are no cells.
 *
 * <p>Layout of a quad, five ints, which {@code lod_pack_quad.glsl} unpacks:
 * <pre>
 * first:  x 13 | z 13 | level 3 | face 3, the place relative to the {@link #anchor}, plus 4096
 * second: y + 4096, 13 | size along a - 1, 5 | size along b - 1, 5 | far 1 | fluid 1 | inset in 1/64 block, 7
 * third:  red 8 | green 8 | blue 8 | corners 8 as in {@link ColumnMesher}
 * fourth: the pack's number of the block 16 | picture 16
 * fifth:  block light 4 | sky light 4 | how much is missing at the top in 1/64 block, 11 | darkness in alpha 1 | darkness per block 12
 * </pre>
 */
final class PackMesher implements MeshBuilder {

    static final int QUAD_INTS = 5;

    static final int OPAQUE = 0;
    static final int CUTOUT = BlockFaces.COUNT;
    static final int TRANSLUCENT = BlockFaces.COUNT * 2;
    static final int FLUID_SKIRTS = BlockFaces.COUNT * 3;
    static final int DARK_SKIRTS = FLUID_SKIRTS + 4;
    static final int GROUPS = DARK_SKIRTS + 4;

    /** Bits per axis of the number of a cell. */
    static final int CELL_BITS = 5;

    /** Edge length of the areas that share an origin. Small enough that a float is exact to a fraction of a pixel. */
    static final int ANCHOR_SPAN = 8192;

    private static final class Workspace {
        final int[][] quads = new int[GROUPS][];
        final long[][] order = new long[GROUPS][];
        final int[] counts = new int[GROUPS];
        int[] all = new int[1 << 16];
        int allCount;
        int[] cells = new int[256];
        int cellInts;
        /** {@link Clusters#order} of the quad that is being added. */
        int near;
    }

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private final ColumnMesher mesher;
    private final BlockTable blocks;
    private final LodPalette palette;
    private final BiomeTints tints;
    private final ShaderPacks.Look look;
    private final float[] shade;
    /** The part of the fifth int that is the same everywhere. */
    private final int darkness;
    private final int seaLevel;
    /** Biome colours by biome and slot, 0 where not asked for yet. */
    private volatile AtomicIntegerArray colors = new AtomicIntegerArray(LodVoxel.MAX_BIOMES * BiomeTints.SLOTS);

    /** @param shade brightness by {@link BlockFaces} number */
    PackMesher(ColumnMesher mesher, BlockTable blocks, LodPalette palette, BiomeTints tints, ShaderPacks.Look look, float[] shade, int seaLevel) {
        this.mesher = mesher;
        this.blocks = blocks;
        this.palette = palette;
        this.tints = tints;
        this.look = look;
        this.shade = shade;
        this.darkness = Math.round(Math.clamp(look.cornerDarkness(), 0f, 1f) * 4095f) << 20 | (look.darknessInAlpha() ? 1 << 19 : 0);
        this.seaLevel = seaLevel;
    }

    /** @return the origin, along one horizontal axis, of vertices around a block coordinate */
    static int anchor(int block) {
        return Math.floorDiv(block, ANCHOR_SPAN) * ANCHOR_SPAN + ANCHOR_SPAN / 2;
    }

    @Override
    public ColumnMesh build(int level, int x, int z, int variant) {
        boolean far = (variant & FAR) != 0;
        ColumnMesh compact = mesher.build(level, x, z, variant);
        Workspace work = WORKSPACE.get();
        work.allCount = 0;
        int span = SectionKey.SECTION_SIZE << level;
        int originX = x * span - anchor(x * span);
        int originZ = z * span - anchor(z * span);
        ColumnMesh.Section[] sections = new ColumnMesh.Section[compact.sections().length];
        for (int i = 0; i < sections.length; i++) {
            ColumnMesh.Section section = compact.sections()[i];
            int first = work.allCount;
            Arrays.fill(work.counts, 0);
            int at = section.first();
            for (int group = 0; group < section.counts().length; group++) {
                for (int n = section.counts()[group]; n > 0; n--, at++) {
                    cut(work, compact.quads()[at * 2], compact.quads()[at * 2 + 1], compact.corners()[at], group, level, far, originX, section.y() * span, originZ);
                }
            }
            collect(work);
            sections[i] = new ColumnMesh.Section(section.y(), first, section.bottom(), section.top(), work.counts.clone(), far ? null : Arrays.copyOf(work.cells, work.cellInts));
        }
        return new ColumnMesh(Arrays.copyOf(work.all, work.allCount * QUAD_INTS), new byte[0], work.allCount, sections, compact.ground());
    }

    /** Appends the quads of a section to the mesh, ordered by group, cell and {@link Clusters#order}. */
    private static void collect(Workspace work) {
        int total = 0;
        for (int count : work.counts) {
            total += count;
        }
        int needed = (work.allCount + total) * QUAD_INTS;
        if (needed > work.all.length) {
            work.all = Arrays.copyOf(work.all, Math.max(needed, work.all.length * 2));
        }
        work.cellInts = 0;
        for (int group = 0; group < GROUPS; group++) {
            int count = work.counts[group];
            if (count == 0) {
                continue;
            }
            long[] order = work.order[group];
            Arrays.sort(order, 0, count);
            int cell = -1;
            for (int i = 0; i < count; i++) {
                int nextCell = (int) (order[i] >> 48);
                if (nextCell != cell) {
                    cell = nextCell;
                    if (work.cellInts + 2 > work.cells.length) {
                        work.cells = Arrays.copyOf(work.cells, work.cells.length * 2);
                    }
                    work.cells[work.cellInts] = cell;
                    work.cells[work.cellInts + 1] = 0;
                    work.cellInts += 2;
                }
                work.cells[work.cellInts - 1]++;
                System.arraycopy(work.quads[group], (int) order[i] * QUAD_INTS, work.all, work.allCount++ * QUAD_INTS, QUAD_INTS);
            }
        }
    }

    /** @return the {@link Clusters#order} of a rectangle */
    static int near(int x, int y, int z, int width, int height, int face) {
        return Clusters.order(x + (face < BlockFaces.EAST ? width / 2 : 0), y + (face > BlockFaces.DOWN ? height / 2 : 0),
                z + (face <= BlockFaces.DOWN ? height / 2 : face >= BlockFaces.EAST ? width / 2 : 0), width, height);
    }

    private void cut(Workspace work, int first, int second, int corners, int group, int level, boolean far, int originX, int originY, int originZ) {
        int x = first & 31;
        int z = first >> 5 & 31;
        int y = first >> 10 & 31;
        int width = (first >> 15 & 31) + 1;
        int height = (first >> 20 & 31) + 1;
        int face = first >> 25 & 7;
        int model = second & 0xFFFF;
        int blockLight = second >> 16 & 15;
        int skyLight = second >> 20 & 15;
        int biome = second >>> 24 | first >>> 28 << 8;

        BakedBlock block = blocks.get(model);
        BakedBlock.Face side = block.faces()[face];
        BlockTable.PackFace picture = blocks.packFace(model, face);
        int id = model == 0 ? -1 : look.blockId(blocks.state(model));
        int light = blockLight | skyLight << 4;
        float bright = side.shaded() ? shade[face] : 1f;
        int plain = color(-1, bright);
        int tinted = side.tint() == 0 ? plain : color(tint(biome, side.tint()), bright);

        int target;
        if (group < ColumnMesh.TRANSLUCENT_GROUP) {
            target = group;
        } else if (group == ColumnMesh.TRANSLUCENT_GROUP) {
            target = TRANSLUCENT + face;
        } else {
            target = group - ColumnMesh.FLUID_SKIRTS + FLUID_SKIRTS;
        }

        int scale = 1 << level;
        int flags = level << 26 | face << 29;
        int inset = side.inset() << 25 | (block.fluid() != 0 ? 1 << 24 : 0);
        BakedBlock.Face surface = block.fluid() != 0 ? block.faces()[BlockFaces.UP] : null;
        int surfaceInset = face == BlockFaces.UP || surface == null ? 0 : surface.inset();
        boolean cutAtSea = block.fluid() != 0 && face != BlockFaces.DOWN;
        if (far) {
            work.near = near(x, y, z, width, height, face);
            int low = originY + y * scale;
            int left = originX + x * scale;
            int back = originZ + z * scale;
            int more = light | (cutAtSea ? missing(low + scale, scale, surfaceInset) : 0) << 8;
            inset |= 1 << 23;
            if (face <= BlockFaces.DOWN) {
                int color = picture.mixed() != null ? color(picture.mixed().color(tint(biome, side.tint())), bright) : tinted;
                add(work, target, 0, flags, left, low, back, width, height, inset, color, corners, id, picture.plain(), more);
            } else {
                add(work, target, 0, flags, left, low, back, width, 1, inset, picture.overlay() < 0 ? tinted : plain, corners, id, picture.tile(), more);
                if (picture.overlay() >= 0) {
                    add(work, CUTOUT + face, 0, flags, left, low, back, width, 1, inset, tinted, corners, id, picture.overlay(), more);
                }
            }
            return;
        }
        for (int b = 0; b < height; b++) {
            for (int a = 0; a < width; a++) {
                int voxelX = x + (face < BlockFaces.EAST ? a : 0);
                int voxelY = y + (face > BlockFaces.DOWN ? b : 0);
                int voxelZ = z + (face <= BlockFaces.DOWN ? b : face >= BlockFaces.EAST ? a : 0);
                work.near = Clusters.order(voxelX, voxelY, voxelZ, 1, 1);
                int low = originY + voxelY * scale;
                int more = light | (cutAtSea ? missing(low + scale, scale, surfaceInset) : 0) << 8;
                int cell = cell(voxelX * scale >> 4, voxelY * scale >> 4, voxelZ * scale >> 4);
                int left = originX + voxelX * scale;
                int back = originZ + voxelZ * scale;
                add(work, target, cell, flags, left, low, back, 1, 1, inset, picture.overlay() < 0 ? tinted : plain, corners, id, picture.tile(), more);
                if (picture.overlay() >= 0) {
                    add(work, CUTOUT + face, cell, flags, left, low, back, 1, 1, inset, tinted, corners, id, picture.overlay(), more);
                }
            }
        }
    }

    /**
     * At sea level the true height of the water is known, the same as in lod_terrain.vsh.
     *
     * @return how far a fluid ends below the top of its voxel, in 1/64 block
     */
    private int missing(int high, int scale, int surfaceInset) {
        return high >= seaLevel && high - scale < seaLevel ? (high - seaLevel) * 64 + surfaceInset : 0;
    }

    private int tint(int biome, int slot) {
        AtomicIntegerArray known = colors;
        int index = biome * BiomeTints.SLOTS + slot;
        int color = known.get(index);
        if (color == 0) {
            color = tints.color(palette, biome, slot);
            known.set(index, color);
        }
        return color;
    }

    /** Asks for all biome colours again. */
    void forgetColors() {
        colors = new AtomicIntegerArray(LodVoxel.MAX_BIOMES * BiomeTints.SLOTS);
    }

    static int cell(int x, int y, int z) {
        return y << CELL_BITS * 2 | z << CELL_BITS | x;
    }

    private static int color(int abgr, float bright) {
        int r = Math.round((abgr & 255) * bright);
        int g = Math.round((abgr >> 8 & 255) * bright);
        int b = Math.round((abgr >> 16 & 255) * bright);
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    /** Adds a quad, see the layout above. Sizes are in voxels, the other numbers are already in their place. */
    private void add(Workspace work, int group, int cell, int flags, int left, int low, int back, int sizeA, int sizeB, int inset, int color, int corners,
            int id, int tile, int more) {
        int index = work.counts[group]++;
        int[] out = work.quads[group];
        if (out == null || (index + 1) * QUAD_INTS > out.length) {
            int capacity = out == null ? 1024 : out.length / QUAD_INTS * 2;
            out = work.quads[group] = out == null ? new int[capacity * QUAD_INTS] : Arrays.copyOf(out, capacity * QUAD_INTS);
            work.order[group] = work.order[group] == null ? new long[capacity] : Arrays.copyOf(work.order[group], capacity);
        }
        work.order[group][index] = (long) cell << 48 | (long) work.near << 32 | index;
        int at = index * QUAD_INTS;
        out[at] = left + ANCHOR_SPAN / 2 | back + ANCHOR_SPAN / 2 << 13 | flags;
        out[at + 1] = low + ANCHOR_SPAN / 2 | sizeA - 1 << 13 | sizeB - 1 << 18 | inset;
        out[at + 2] = color & 0xFFFFFF | corners << 24;
        out[at + 3] = id & 0xFFFF | tile << 16;
        out[at + 4] = more | darkness;
    }
}
