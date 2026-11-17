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

    /** Rock id for a stone block at this place, or null to keep vanilla stone. */
    public static String rockAt(NoiseGenerator noise, int x, int y, int z) {
        float p = noise.noise2(x / 650.0f + 503.0f, z / 650.0f - 311.0f);
        String[] group;
        int province;
        if (p < -0.35f) { group = NovigenRocks.IGNEOUS_INTRUSIVE; province = 0; }
        else if (p < 0.05f) { group = NovigenRocks.SEDIMENTARY; province = 1; }
        else if (p < 0.4f) { group = NovigenRocks.METAMORPHIC; province = 2; }
        else { group = NovigenRocks.IGNEOUS_EXTRUSIVE; province = 3; }

        float tilt = noise.noise2(x / 110.0f + 17.0f, z / 110.0f + 71.0f) * 9.0f;
        int band = Math.floorDiv((int) (y + tilt), 13);
        long h = mix(band, Math.floorDiv(x, 420), mix(Math.floorDiv(z, 420), province, 7L));
        int pick = (int) ((h >>> 20) % (group.length + 1 + group.length / 3));
        return pick >= group.length ? null : group[pick];
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes) {
        if (NovigenRocks.raw("granite") == null) return; // registry not available (unit tests)
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = minX + lx;
                int z = minZ + lz;
                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                for (int y = 0; y <= top; y++) {
                    pos.set(x, y, z);
                    BlockState cur = level.getBlockState(pos);
                    if (!cur.is(Blocks.STONE)) continue;
                    String rock = rockAt(noise, x, y, z);
                    if (rock == null) continue;
                    BlockState state = NovigenRocks.raw(rock);
                    if (state != null) level.setBlock(pos, state, 2);
                }
            }
        }
    }
}
