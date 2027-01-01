package com.ashfall.terrain.worldgen;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Fills a whole empty chunk with the blocks of {@link TerraColumns#fillTerrain}: sections of one block are made at once, only the others are written block by block, and
 * the height maps are set from the heights instead of being asked about every block.
 */
final class TerraFill {

    private TerraFill() {}

    /** @param surface the ground height of every column, index {@code z << 4 | x} */
    static void fill(ChunkAccess chunk, int[] surface, int minY, int seaLevel) {
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int height : surface) {
            lowest = Math.min(lowest, height);
            highest = Math.max(highest, height);
        }
        int top = Math.max(highest, seaLevel);
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            int y0 = (chunk.getMinSectionY() + i) << 4;
            if (y0 > top) break;
            LevelChunkSection section = sections[i];
            BlockState whole = whole(y0, minY, lowest, highest, seaLevel);
            if (whole != null && section.hasOnlyAir()) {
                sections[i] = new LevelChunkSection(section.getStates().recreate(whole, 0), section.getBiomes());
                continue;
            }
            section.acquire();
            try {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int ground = surface[z << 4 | x];
                        for (int y = y0; y < y0 + 16; y++) {
                            BlockState state = blockAt(baseX + x, baseZ + z, y, ground, minY, seaLevel);
                            if (state != null) section.setBlockState(x, y & 15, z, state, false);
                        }
                    }
                }
            } finally {
                section.release();
            }
        }
        for (Heightmap.Types type : Heightmap.Types.values()) {
            boolean always = type == Heightmap.Types.OCEAN_FLOOR_WG || type == Heightmap.Types.WORLD_SURFACE_WG;
            if (!always && !chunk.hasPrimedHeightmap(type)) continue;
            Heightmap map = chunk.getOrCreateHeightmapUnprimed(type);
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int ground = surface[z << 4 | x];
                    map.update(x, ground, z, ground < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE);
                    if (ground < seaLevel) map.update(x, seaLevel, z, TerraColumns.WATER);
                }
            }
        }
    }

    /** the one block a section is made of, or null when it has several */
    private static BlockState whole(int y0, int minY, int lowest, int highest, int seaLevel) {
        if (y0 >= minY + 5 && y0 + 15 <= lowest) return y0 < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE;
        if (y0 > highest && y0 + 15 <= seaLevel) return TerraColumns.WATER;
        return null;
    }

    /** {@link TerraColumns#fillTerrain} for one block; null where it leaves air */
    static BlockState blockAt(int x, int z, int y, int ground, int minY, int seaLevel) {
        if (y < minY + 5) return y == minY || ((x * 31 + z * 17 + y * 13) & 3) == 0 ? TerraColumns.BEDROCK : TerraColumns.DEEPSLATE;
        if (y <= ground) return y < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE;
        return y <= seaLevel ? TerraColumns.WATER : null;
    }
}
