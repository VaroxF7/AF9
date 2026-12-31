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
 * <p>Layout of a vertex, seven ints: position as three floats, relative to the {@link #anchor}; colour RGBA8; place in the
 * atlas, two unsigned shorts; block light, sky light, two bytes, and block number, one short; centre of the picture, two
 * unsigned shorts. The direction comes from {@link LodPipelines#PACK_FACE}, once per draw.
 */
final class PackMesher implements MeshBuilder {

    static final int VERTEX_INTS = 7;
    static final int QUAD_INTS = VERTEX_INTS * 4;

    static final int OPAQUE = 0;
    static final int CUTOUT = BlockFaces.COUNT;
    static final int TRANSLUCENT = BlockFaces.COUNT * 2;
    static final int FLUID_SKIRTS = BlockFaces.COUNT * 3;
    static final int DARK_SKIRTS = FLUID_SKIRTS + 4;
    static final int GROUPS = DARK_SKIRTS + 4;

    /** Bits per axis of the number of a cell. */
    static final int CELL_BITS = 5;

    /** Edge length of the areas that share an origin. Small enough that a float is exact to a fraction of a pixel. */
    private static final int ANCHOR_SPAN = 8192;

    private static final class Workspace {
        final int[][] quads = new int[GROUPS][];
        final long[][] order = new long[GROUPS][];
        final int[] counts = new int[GROUPS];
        int[] all = new int[1 << 16];
        int allCount;
        int[] cells = new int[256];
        int cellInts;
    }

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private final ColumnMesher mesher;
    private final BlockTable blocks;
    private final LodPalette palette;
    private final BiomeTints tints;
    private final ShaderPacks.Look look;
    private final float[] shade;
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
        this.seaLevel = seaLevel;
    }

    /** @return the origin, along one horizontal axis, of vertices around a block coordinate */
    static int anchor(int block) {
        return Math.floorDiv(block, ANCHOR_SPAN) * ANCHOR_SPAN + ANCHOR_SPAN / 2;
    }

    @Override
    public ColumnMesh build(int level, int x, int z) {
        ColumnMesh compact = mesher.build(level, x, z);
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
                    cut(work, compact.quads()[at * 2], compact.quads()[at * 2 + 1], compact.corners()[at], group, level, originX, section.y() * span, originZ);
                }
            }
            collect(work);
            sections[i] = new ColumnMesh.Section(section.y(), first, work.counts.clone(), Arrays.copyOf(work.cells, work.cellInts));
        }
        return new ColumnMesh(Arrays.copyOf(work.all, work.allCount * QUAD_INTS), new byte[0], work.allCount, sections);
    }

    /** Appends the quads of a section to the mesh, ordered by group and cell. */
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
                int nextCell = (int) (order[i] >> 32);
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

    private void cut(Workspace work, int first, int second, int corners, int group, int level, int originX, int originY, int originZ) {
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
        int id = model == 0 ? -1 : look.blockId(palette.state(model));
        int kind = blockLight << 4 | skyLight << 12 | id << 16;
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
        float inset = side.inset() / 64f;
        BakedBlock.Face surface = block.fluid() != 0 ? block.faces()[BlockFaces.UP] : null;
        for (int b = 0; b < height; b++) {
            for (int a = 0; a < width; a++) {
                int voxelX = x + (face < BlockFaces.EAST ? a : 0);
                int voxelY = y + (face > BlockFaces.DOWN ? b : 0);
                int voxelZ = z + (face <= BlockFaces.DOWN ? b : face >= BlockFaces.EAST ? a : 0);
                float low = originY + voxelY * scale;
                float high = low + scale;
                if (block.fluid() != 0 && face != BlockFaces.DOWN && high >= seaLevel && low < seaLevel) {
                    // The same as in lod_terrain.vsh: at sea level the true height of the water is known.
                    high = seaLevel - (face == BlockFaces.UP || surface == null ? 0f : surface.inset() / 64f);
                }
                int cell = cell(voxelX * scale >> 4, voxelY * scale >> 4, voxelZ * scale >> 4);
                float left = originX + voxelX * scale;
                float back = originZ + voxelZ * scale;
                add(work, target, cell, face, left, low, back, high, scale, inset, picture.overlay() < 0 ? tinted : plain, corners, kind, picture.tile());
                if (picture.overlay() >= 0) {
                    add(work, CUTOUT + face, cell, face, left, low, back, high, scale, inset, tinted, corners, kind, picture.overlay());
                }
            }
        }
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

    /** @param blocks how many blocks darken the corner, see {@link ColumnMesher} */
    private int darken(int color, int blocks) {
        if (blocks == 0 || look.cornerDarkness() == 0f) {
            return color;
        }
        float light = 1f - blocks * look.cornerDarkness();
        return look.darknessInAlpha() ? color & 0xFFFFFF | Math.round(light * 255f) << 24 : color(color, light);
    }

    private void add(Workspace work, int group, int cell, int face, float left, float low, float back, float high, int scale, float inset,
                            int color, int corners, int kind, int tile) {
        int index = work.counts[group]++;
        int[] out = work.quads[group];
        if (out == null || (index + 1) * QUAD_INTS > out.length) {
            int capacity = out == null ? 256 : out.length / QUAD_INTS * 2;
            out = work.quads[group] = out == null ? new int[capacity * QUAD_INTS] : Arrays.copyOf(out, capacity * QUAD_INTS);
            work.order[group] = work.order[group] == null ? new long[capacity] : Arrays.copyOf(work.order[group], capacity);
        }
        work.order[group][index] = (long) cell << 32 | index;
        int at = index * QUAD_INTS;
        int middle = TileAtlas.packPlace(tile, 0.5f, 0.5f);
        for (int corner = 0; corner < 4; corner++) {
            // Corners run counter-clockwise when the face is seen from outside, as in lod_terrain.vsh.
            boolean alongA = corner == 1 || corner == 2;
            boolean alongB = corner >= 2;
            if (face == BlockFaces.UP || face == BlockFaces.NORTH || face == BlockFaces.EAST) {
                boolean swap = alongA;
                alongA = alongB;
                alongB = swap;
            }
            float px;
            float py;
            float pz;
            if (face <= BlockFaces.DOWN) {
                px = left + (alongA ? scale : 0);
                py = face == BlockFaces.UP ? high - inset : low + inset;
                pz = back + (alongB ? scale : 0);
            } else if (face <= BlockFaces.NORTH) {
                px = left + (alongA ? scale : 0);
                py = alongB ? high : low;
                pz = face == BlockFaces.SOUTH ? back + scale - inset : back + inset;
            } else {
                px = face == BlockFaces.EAST ? left + scale - inset : left + inset;
                py = alongB ? high : low;
                pz = back + (alongA ? scale : 0);
            }
            out[at++] = Float.floatToRawIntBits(px);
            out[at++] = Float.floatToRawIntBits(py);
            out[at++] = Float.floatToRawIntBits(pz);
            out[at++] = darken(color, corners >> (alongA ? 2 : 0) + (alongB ? 4 : 0) & 3);
            out[at++] = TileAtlas.packPlace(tile, alongA ? 1f : 0f, alongB ? 1f : 0f);
            out[at++] = kind;
            out[at++] = middle;
        }
    }
}
