package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import com.ashfall.terrain.AshfallRocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * TerraFirmaCraft-style rock provinces and strata (own algorithm; the rock blocks and textures come from TFC, EUPL-1.2).
 * Large provinces are sedimentary, metamorphic, or igneous (intrusive or extrusive); inside one, tilted horizontal layers
 * of its rocks stack with height. Runs AFTER the biome decoration, so GregTechCEu's ore veins (which target plain stone)
 * are already in place and keep working: only plain stone above y 0 is replaced, ore blocks, deepslate, dirt and caves stay.
 * About one layer in five stays vanilla stone.
 */
public final class AshfallRockLayers {

    private AshfallRockLayers() {}

    private static long mix(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();

    private static BlockState stateOf(String rock) {
        BlockState st = STATES.get(rock);
        if (st == null) {
            st = AshfallRocks.raw(rock);
            if (st != null) STATES.put(rock, st);
        }
        return st;
    }

    /**
     * What one column's rock layers are. Rock changes follow the contours of low-frequency noise (so edges wind like natural
     * outcrops, no straight lines), one rock dominates a wide area, layers are thick (about 28 blocks), tilt and ripple with
     * noise, and the layer boundary is ragged by a per-block jitter so rocks interleave over a few blocks instead of a hard cut.
     */
    private static final class Plan {
        final String[] group;
        final int province;
        final float base; // -1..1, where in the province's rock list this place sits
        final float tilt;
        final int x;
        final int z;

        Plan(NoiseGenerator noise, int x, int z) {
            this.x = x;
            this.z = z;
            float p = noise.noise2(x / 650.0f + 503.0f, z / 650.0f - 311.0f);
            if (p < -0.35f) { group = AshfallRocks.IGNEOUS_INTRUSIVE; province = 0; }
            else if (p < 0.05f) { group = AshfallRocks.SEDIMENTARY; province = 1; }
            else if (p < 0.4f) { group = AshfallRocks.METAMORPHIC; province = 2; }
            else { group = AshfallRocks.IGNEOUS_EXTRUSIVE; province = 3; }
            float b = noise.noise2(x / 420.0f - 77.0f, z / 420.0f + 233.0f) + noise.noise2(x / 130.0f + 5.0f, z / 130.0f - 19.0f) * 0.22f;
            base = Math.max(-1.0f, Math.min(1.0f, b * 1.4f));
            // low-frequency tilt of the strata plus a gentle ripple, never flat stripes
            tilt = noise.noise2(x / 170.0f + 17.0f, z / 170.0f + 71.0f) * 18.0f + noise.noise2(x / 41.0f - 3.0f, z / 41.0f + 29.0f) * 3.0f;
        }

        /** Rock id at this height, or null for vanilla stone. */
        String rock(int y) {
            long j = mix(x, y, z * 31L + 5L);
            int jitter = (int) ((j >>> 33) % 5) - 2; // -2..2: layers interleave over a few blocks
            int band = Math.floorDiv((int) (y + tilt) + jitter, 28);
            long h = mix(band, province, 11L);
            float offs = ((h >>> 24) & 0xFFFF) / 65535.0f * 0.5f - 0.25f; // small step from layer to layer: one rock dominates
            float v = Math.max(-1.0f, Math.min(1.0f, base * 0.8f + offs));
            int slots = group.length + 1 + group.length / 4; // the extras are vanilla stone
            int pick = Math.min(slots - 1, (int) ((v * 0.5f + 0.5f) * slots));
            return pick >= group.length ? null : group[pick];
        }
    }

    /**
     * Pure analytical strata query at {@code (x, y, z)} returning the rock id (e.g. {@code "granite"})
     * or {@code null} for vanilla stone. Safe to call from any thread without registries.
     */
    public static String rockIdAt(NoiseGenerator noise, int x, int y, int z) {
        if (y < 0) return null;
        return new Plan(noise, x, z).rock(y);
    }

    /**
     * Replaces the plain stone of one column between y 0 and {@code topY} with its rock layers. The one rule for the real chunks
     * ({@link #populateChunk}) and for analytical LOD builders ({@link AshfallColumns#buildColumn}), so the LODs show the same rocks.
     */
    public static void applyColumn(AshfallColumns.Column col, NoiseGenerator noise, int x, int z, int topY) {
        if (stateOf("granite") == null) return; // registry not available (unit tests)
        Plan plan = new Plan(noise, x, z);
        for (int y = 0; y <= topY; y++) {
            if (!col.get(y).is(Blocks.STONE)) continue;
            String rock = plan.rock(y);
            if (rock == null) continue;
            BlockState state = stateOf(rock);
            if (state != null) col.set(y, state);
        }
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, AshfallBiomeSource biomes) {
        if (stateOf("granite") == null) return; // registry not available (unit tests)
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = minX + lx;
                int z = minZ + lz;
                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                Plan plan = new Plan(noise, x, z);
                for (int y = 0; y <= top; y++) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).is(Blocks.STONE)) continue;
                    String rock = plan.rock(y);
                    if (rock == null) continue;
                    BlockState state = stateOf(rock);
                    if (state != null) level.setBlock(pos, state, 2);
                }
            }
        }
    }
}
