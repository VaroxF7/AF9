package me.cortex.voxy.seedgen.terrain;

/**
 * Common tile-building interface for the analytic SeedGen ({@link SeedTerrain}) and the
 * novigen from-the-seed predictor ({@link NovigenSeedTerrain}). Both are client side only.
 */
public interface TileGenerator {
    long seed();

    int minY();

    int maxY();

    boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink);
}
