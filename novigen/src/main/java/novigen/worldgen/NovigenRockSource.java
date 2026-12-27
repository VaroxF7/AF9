package novigen.worldgen;

/** Where a rock comes from: a prefab that was read ({@link NovigenPrefab}), or one that is carved when it is needed ({@link NovigenMountain}). */
interface NovigenRockSource {

    NovigenPrefab get();

    /** No block of it lies farther than this from its middle, along x or z, however it is turned. */
    int reach();
}
