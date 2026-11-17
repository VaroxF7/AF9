package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.NovigenRocks;
import novigen.util.NoiseGenerator;

/**
 * TerraFirmaCraft-style rock provinces and strata (own algorithm; the rock blocks and textures come from TFC, EUPL-1.2).
 * Large provinces are sedimentary, metamorphic, or igneous (intrusive or extrusive); inside one, tilted horizontal layers
 * of its rocks stack with height. Runs AFTER the biome decoration, so GregTechCEu's ore veins (which target plain stone)
 * are already in place and keep working: only plain stone above y 0 is replaced, ore blocks, deepslate, dirt and caves stay.
 * About one layer in five stays vanilla stone.
 */
public final class NovigenRockLayers {

    private NovigenRockLayers() {}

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
            st = NovigenRocks.raw(rock);
            if (st != null) STATES.put(rock, st);
        }
        return st;
    }

    /** What one column's rock layers are: the province's rocks and the tilt of its strata. Computed once per column. */
    private static final class Plan {
        final String[] group;
        final int province;
        final float tilt;
        final long cellA;
        final long cellB;

        Plan(NoiseGenerator noise, int x, int z) {
            float p = noise.noise2(x / 650.0f + 503.0f, z / 650.0f - 311.0f);
            if (p < -0.35f) { group = NovigenRocks.IGNEOUS_INTRUSIVE; province = 0; }
            else if (p < 0.05f) { group = NovigenRocks.SEDIMENTARY; province = 1; }
            else if (p < 0.4f) { group = NovigenRocks.METAMORPHIC; province = 2; }
            else { group = NovigenRocks.IGNEOUS_EXTRUSIVE; province = 3; }
            tilt = noise.noise2(x / 110.0f + 17.0f, z / 110.0f + 71.0f) * 9.0f;
            cellA = Math.floorDiv(x, 420);
            cellB = Math.floorDiv(z, 420);
        }

        /** Rock id at this height, or null for vanilla stone. */
        String rock(int y) {
            int band = Math.floorDiv((int) (y + tilt), 13);
            long h = mix(band, cellA, mix(cellB, province, 7L));
            int pick = (int) ((h >>> 20) % (group.length + 1 + group.length / 3));
            return pick >= group.length ? null : group[pick];
        }
    }

    /**
     * Replaces the plain stone of one column between y 0 and {@code topY} with its rock layers. The one rule for the real chunks
     * ({@link #populateChunk}) and for Noviux SeedGen ({@link NovigenColumns#buildColumn}), so the LODs show the same rocks.
     */
    public static void applyColumn(NovigenColumns.Column col, NoiseGenerator noise, int x, int z, int topY) {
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

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes) {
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
