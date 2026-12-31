package com.ashfall.lod.render;

/**
 * Finished quads of one column: all sections of one level that stand on each other.
 *
 * @param quads    two ints per quad, see {@link ColumnMesher}
 * @param count    number of quads
 * @param sections the sections in {@code quads}, in order
 */
record ColumnMesh(int[] quads, int count, Section[] sections) {

    /** Opaque and cutout quads are grouped by direction, translucent ones are one group. */
    static final int GROUPS = BlockFaces.COUNT * 2 + 1;
    static final int TRANSLUCENT_GROUP = BlockFaces.COUNT * 2;

    /**
     * @param y      section coordinate in its level
     * @param first  first quad
     * @param counts quads per group, in order
     */
    record Section(int y, int first, int[] counts) {}
}
