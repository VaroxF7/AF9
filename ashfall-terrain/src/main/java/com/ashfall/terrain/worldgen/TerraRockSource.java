package com.ashfall.terrain.worldgen;

/** Where a rock comes from: a prefab that was read ({@link TerraPrefab}), or one that is carved when it is needed ({@link TerraMountain}). */
interface TerraRockSource {

    TerraPrefab get();

    /** No block of it lies farther than this from its middle, along x or z, however it is turned. */
    int reach();
}
