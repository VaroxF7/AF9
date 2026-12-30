package com.ashfall.lod.api;

/**
 * Clean-room analytical terrain query interface consumed by {@code ashfall-lod}'s background
 * distant-terrain feeder.
 *
 * <p>Bridged dynamically to {@code ashfall-terrain}'s {@code ITerrainQueryApi} (both column and
 * grid queries, including hydrology streams/lakes) so distant LODs populate seamlessly out to
 * 512+ chunks without triggering full chunk generation.
 */
public interface TerrainColumnSampler {

    /**
     * Samples a single world-space column at {@code (blockX, blockZ)}.
     * Implementations MUST be thread-safe and lock-free for concurrent background workers.
     */
    ColumnSample sampleColumn(String dimensionId, long worldSeed, int blockX, int blockZ);

    /**
     * Samples a regular {@code width x depth} grid starting at {@code (originBlockX, originBlockZ)}
     * with voxel spacing {@code stepBlocks} (e.g. 1, 2, 4, 8, or 16 blocks for LOD levels 0..4).
     *
     * @return row-major array of length {@code width * depth} indexed as {@code z * width + x}.
     */
    default ColumnSample[] sampleGrid(
            String dimensionId,
            long worldSeed,
            int originBlockX,
            int originBlockZ,
            int width,
            int depth,
            int stepBlocks
    ) {
        ColumnSample[] out = new ColumnSample[width * depth];
        for (int gz = 0; gz < depth; gz++) {
            int wz = originBlockZ + gz * stepBlocks;
            for (int gx = 0; gx < width; gx++) {
                int wx = originBlockX + gx * stepBlocks;
                out[gz * width + gx] = sampleColumn(dimensionId, worldSeed, wx, wz);
            }
        }
        return out;
    }

    /**
     * Analytical column summary returned by terrain/hydrology providers.
     */
    record ColumnSample(
            int surfaceY,
            int seaLevelY,
            int waterSurfaceY,
            boolean isStreamOrLake,
            boolean isCascade,
            int surfaceModelId,
            int subsurfaceModelId,
            int deepStoneModelId,
            int fluidModelId,
            int biomeId,
            int skyLight
    ) {
        public boolean hasWater() {
            return waterSurfaceY > surfaceY && fluidModelId != 0;
        }
    }
}
