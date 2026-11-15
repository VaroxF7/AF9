package me.cortex.voxy.seedgen.terrain;

/**
 * Common tile-building interface for both analytic SeedGen ({@link SeedTerrain})
 * and real {@code ServerLevel} chunk-generator backed LOD generation
 * ({@link RealChunkTileGenerator}).
 */
public interface TileGenerator {
    long seed();

    int minY();

    int maxY();

    boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink);
}
