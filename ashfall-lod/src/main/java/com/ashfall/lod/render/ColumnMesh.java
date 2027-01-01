package com.ashfall.lod.render;

/**
 * Finished quads of one column: all sections of one level that stand on each other.
 *
 * @param quads    two ints per quad, see {@link ColumnMesher}, or {@link PackMesher#QUAD_INTS} for shader packs
 * @param corners  darkness of the corners of each quad, see {@link ColumnMesher}. Empty for shader packs, whose vertices contain it
 * @param count    number of quads
 * @param sections the sections that have quads, from the lowest to the highest
 * @param ground   for {@link #GROUND_CELLS} x {@link #GROUND_CELLS} parts of the column, z slowest: the height in blocks up to
 *                 which nobody can see through, see {@link Horizon}
 */
record ColumnMesh(int[] quads, byte[] corners, int count, Section[] sections, short[] ground) {

    static final int GROUND_CELLS = 4;

    /**
     * Opaque and cutout quads are grouped by direction, translucent ones are one group. Then come two times four groups
     * for the border of the column, one per horizontal direction from {@link BlockFaces#SOUTH} on: sides of fluids, and
     * dark walls in front of everything that is left out for want of daylight. They are only drawn towards an area in
     * finer detail, which has its surface at a slightly different height and shows its caves and deep water.
     */
    static final int GROUPS = BlockFaces.COUNT * 2 + 9;
    static final int FLUID_SKIRTS = BlockFaces.COUNT * 2 + 1;
    static final int DARK_SKIRTS = FLUID_SKIRTS + 4;
    static final int TRANSLUCENT_GROUP = BlockFaces.COUNT * 2;

    /**
     * @param y      section coordinate in its level
     * @param first  first quad
     * @param bottom lowest block height of all quads
     * @param top    highest block height of all quads
     * @param counts quads per group, in order
     * @param cells  only for shader packs, and not in {@link MeshBuilder#FAR} meshes: for each group in turn, pairs of a {@link PackMesher#cell} and the number of its quads
     */
    record Section(int y, int first, int bottom, int top, int[] counts, int[] cells) {}
}
