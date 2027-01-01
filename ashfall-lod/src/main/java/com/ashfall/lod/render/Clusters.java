package com.ashfall.lod.render;

import com.ashfall.lod.core.SectionKey;

import java.util.Arrays;

/**
 * Cuts a mesh into groups of up to {@value #QUADS} neighbouring quads. The graphics card leaves out whole groups, see
 * {@link GpuCulling}, so a group should fill as small a box as possible.
 *
 * <p>Layout of a group, three ints:
 * <pre>
 * first:  place of its first quad
 * second: lowest voxel x 5 | y 5 | z 5 | highest voxel x 5 | y 5 | z 5, both inside the section
 * third:  quads - 1, 6 | {@link BlockFaces} number 3, {@value #ANY_FACE} if it contains several
 * </pre>
 *
 * @param words    three ints per group
 * @param sections for each section of the mesh: the place of its first group, then the number of groups of each of its quad groups
 */
record Clusters(int[] words, int[][] sections) {

    static final int QUADS = 64;
    static final int INTS = 3;
    static final int ANY_FACE = 7;

    private static final int EDGE = SectionKey.SECTION_SIZE;

    int count() {
        return words.length / INTS;
    }

    /**
     * Sorts neighbours next to each other.
     *
     * @param x middle of the quad in voxels, as are y and z
     * @return a key of 10 bits. Large quads come last, because one of them would make the box of a whole group large
     */
    static int order(int x, int y, int z, int width, int height) {
        int key = 0;
        for (int bit = 4; bit >= 2; bit--) {
            key = key << 3 | (y >> bit & 1) << 2 | (z >> bit & 1) << 1 | x >> bit & 1;
        }
        return width > 8 || height > 8 ? key | 1 << 9 : key;
    }

    /** @param pack whether the quads are those of {@link PackMesher} */
    static Clusters of(ColumnMesh mesh, int level, int x, int z, boolean pack) {
        int[] words = new int[Math.max(16, mesh.count() / 16) * INTS];
        int count = 0;
        int[][] sections = new int[mesh.sections().length][];
        int span = EDGE << level;
        int originX = pack ? x * span - PackMesher.anchor(x * span) : 0;
        int originZ = pack ? z * span - PackMesher.anchor(z * span) : 0;
        int[] box = new int[6];
        for (int s = 0; s < sections.length; s++) {
            ColumnMesh.Section section = mesh.sections()[s];
            int[] counts = section.counts();
            int[] out = sections[s] = new int[counts.length + 1];
            out[0] = count;
            int quad = section.first();
            for (int group = 0; group < counts.length; group++) {
                out[group + 1] = (counts[group] + QUADS - 1) / QUADS;
                for (int left = counts[group]; left > 0; left -= QUADS) {
                    int size = Math.min(left, QUADS);
                    Arrays.fill(box, 0, 3, EDGE);
                    Arrays.fill(box, 3, 6, 0);
                    int face = -1;
                    for (int i = 0; i < size; i++) {
                        int next = pack ? packBox(mesh.quads(), (quad + i) * PackMesher.QUAD_INTS, level, originX, section.y() * span, originZ, box)
                                : compactBox(mesh.quads(), (quad + i) * 2, box);
                        face = face < 0 || face == next ? next : ANY_FACE;
                    }
                    if ((count + 1) * INTS > words.length) {
                        words = Arrays.copyOf(words, words.length * 2);
                    }
                    int at = count++ * INTS;
                    words[at] = quad;
                    words[at + 1] = box[0] | box[1] << 5 | box[2] << 10 | box[3] << 15 | box[4] << 20 | box[5] << 25;
                    words[at + 2] = size - 1 | face << 6;
                    quad += size;
                }
            }
        }
        return new Clusters(Arrays.copyOf(words, count * INTS), sections);
    }

    private static int compactBox(int[] quads, int at, int[] box) {
        int first = quads[at];
        int face = first >> 25 & 7;
        include(box, first & 31, first >> 10 & 31, first >> 5 & 31, first >> 15 & 31, first >> 20 & 31, face);
        return face;
    }

    private static int packBox(int[] quads, int at, int level, int originX, int originY, int originZ, int[] box) {
        int half = PackMesher.ANCHOR_SPAN / 2;
        int face = quads[at] >>> 29;
        int x = (quads[at] & 8191) - half - originX >> level;
        int z = (quads[at] >> 13 & 8191) - half - originZ >> level;
        int y = (quads[at + 1] & 8191) - half - originY >> level;
        include(box, x, y, z, quads[at + 1] >> 13 & 31, quads[at + 1] >> 18 & 31, face);
        return face;
    }

    /** @param a how far the quad reaches beyond its first voxel along its first axis, and b along its second */
    private static void include(int[] box, int x, int y, int z, int a, int b, int face) {
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x + (face < BlockFaces.EAST ? a : 0));
        box[4] = Math.max(box[4], y + (face > BlockFaces.DOWN ? b : 0));
        box[5] = Math.max(box[5], z + (face <= BlockFaces.DOWN ? b : face >= BlockFaces.EAST ? a : 0));
    }
}
