package com.ashfall.terrain.api;

/**
 * Thread-safe, lock-free analytical terrain & hydrology query API exposed by {@code ashfall_terrain}
 * for background LOD generation ({@code ashfall_lod}), seasonal climate integration ({@code ashfall_seasons}),
 * and external worldgen tools.
 *
 * <p>All methods are pure, deterministic functions of {@code (seed, coordinates, seaLevel)} and require
 * NO {@code ServerLevel}, chunk locks, or main-thread access.
 */
public interface ITerrainQueryApi {

    /**
     * Fastest analytical solid surface elevation query at {@code (blockX, blockZ)}.
     */
    int sampleHeight(long seed, int blockX, int blockZ, int seaLevel);

    /**
     * Full analytical terrain, biome, rock strata, and hydrology sample at {@code (blockX, blockZ)}.
     */
    ColumnSample sampleColumn(long seed, int blockX, int blockZ, int seaLevel);

    /**
     * Vectorized flat-array grid sample of {@code sizeX * sizeZ} columns spaced by {@code step} blocks.
     * Coordinates sampled are {@code (originBlockX + gx * step, originBlockZ + gz * step)}.
     */
    GridSample sampleGrid(long seed, int originBlockX, int originBlockZ, int step, int sizeX, int sizeZ, int seaLevel);

    /**
     * Standalone clean-room hydrology query (downhill streams, alpine lakes, waterfalls) at {@code (blockX, blockZ)}.
     */
    HydrologySample sampleHydrology(long seed, int blockX, int blockZ, int seaLevel);

    /**
     * Analytical rock strata block ID at {@code (blockX, blockY, blockZ)}
     * (e.g. {@code "ashfall_terrain:granite"}, {@code "minecraft:stone"}, {@code "minecraft:deepslate"}).
     */
    String sampleRockLayer(long seed, int blockX, int blockY, int blockZ);
}
