package com.ashfall.lod.render;

/** Makes the mesh of one column. Called on the worker threads. */
interface MeshBuilder {

    /**
     * For shader packs, where a picture cannot be repeated on a large quad: in areas so far away that a voxel is only a pixel or
     * two wide, upright faces are the same along their whole width and only differ from bottom to top, and the others are the
     * same everywhere. That allows larger quads.
     */
    int FAR = 1;
    /** With caves that no daylight reaches, for when the player is in one. Only the finest level has them. */
    int CAVES = 2;

    /** @param variant {@link #FAR} and {@link #CAVES} */
    ColumnMesh build(int level, int x, int z, int variant);
}
