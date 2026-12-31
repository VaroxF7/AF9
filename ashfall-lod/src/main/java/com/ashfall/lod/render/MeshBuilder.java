package com.ashfall.lod.render;

/** Makes the mesh of one column. Called on the worker threads. */
interface MeshBuilder {

    ColumnMesh build(int level, int x, int z);
}
