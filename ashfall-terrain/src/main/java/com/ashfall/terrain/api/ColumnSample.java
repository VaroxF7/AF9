package com.ashfall.terrain.api;

/**
 * Immutable analytical terrain & hydrology sample for a single world column {@code (blockX, blockZ)}.
 * Safe to allocate/consume from any background thread (e.g., {@code ashfall-lod} workers).
 *
 * @param blockX            World block X coordinate.
 * @param blockZ            World block Z coordinate.
 * @param surfaceY          Solid terrain surface Y.
 * @param waterSurfaceY     Water surface Y when submerged (ocean, river, stream, lake), or {@link Integer#MIN_VALUE} when dry.
 * @param biomeId           Canonical biome resource ID (e.g. {@code "minecraft:taiga"}, {@code "ashfall_terrain:emerald_mountains"}).
 * @param surfaceRockId     Analytical strata rock block ID at surface (e.g. {@code "ashfall_terrain:granite"}, {@code "minecraft:stone"}).
 * @param topBlockId        Top surface block ID (e.g. {@code "minecraft:grass_block"}, {@code "minecraft:snow_block"}).
 * @param subsurfaceBlockId Subsurface filler block ID (e.g. {@code "minecraft:dirt"}, {@code "minecraft:sandstone"}).
 * @param temperature       Normalized climate temperature value.
 * @param humidity          Normalized climate humidity value.
 * @param mountainMask      Mountain range influence in {@code [0, 1]}.
 * @param slope             Local terrain slope magnitude (blocks/block).
 * @param hydrology         Hydrological stream/lake/waterfall state at this column (never null).
 */
public record ColumnSample(
        int blockX,
        int blockZ,
        int surfaceY,
        int waterSurfaceY,
        String biomeId,
        String surfaceRockId,
        String topBlockId,
        String subsurfaceBlockId,
        float temperature,
        float humidity,
        float mountainMask,
        float slope,
        HydrologySample hydrology
) {
    public boolean isSubmerged() {
        return waterSurfaceY != Integer.MIN_VALUE && waterSurfaceY >= surfaceY;
    }
}
