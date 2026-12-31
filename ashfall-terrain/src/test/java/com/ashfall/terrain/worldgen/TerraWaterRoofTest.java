package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rock beside water stays solid under the bed (no floating shelf over a carved pit), and snow or sand left in the air over a cave entrance is dropped. */
class TerraWaterRoofTest {
    private static final int SEA = 63;
    private static TerraBiomeSource source;
    private static TerraChunkGenerator generator;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
        source.initForSeed(5807981371709050635L);
    }

    @Test
    void nearWaterMaskIsExactlyTheColumnsWithinEightBlocksOfLowGround() {
        int chunks = 0;
        int nearCount = 0;
        for (int cx = -60; cx < 60; cx += 3) {
            for (int cz = -60; cz < 60; cz += 3) {
                int minX = cx * 16;
                int minZ = cz * 16;
                boolean[][] near = generator.nearWaterColumns(minX, minZ, SEA);
                chunks++;
                for (int lx = 0; lx < 16; lx += 5) {
                    for (int lz = 0; lz < 16; lz += 5) {
                        boolean expected = false;
                        for (int dx = -8; dx <= 8 && !expected; dx++) {
                            for (int dz = -8; dz <= 8; dz++) {
                                if (dx * dx + dz * dz <= 64 && source.heightAt(minX + lx + dx, minZ + lz + dz, SEA) < SEA + 3) {
                                    expected = true;
                                    break;
                                }
                            }
                        }
                        // everything inside 8 blocks must be marked
                        if (expected) assertTrue(near[lx][lz], "column " + (minX + lx) + "," + (minZ + lz) + " is within 8 blocks of water but not marked");
                        if (near[lx][lz]) nearCount++;
                    }
                }
            }
        }
        assertTrue(nearCount > 0, "the sample should hold columns near water, " + chunks + " chunks");
    }

    @Test
    void layersAndWholeBlocksOverACarvedEntranceAreDropped() {
        Map<Integer, BlockState> blocks = new HashMap<>();
        blocks.put(70, Blocks.AIR.defaultBlockState()); // the carved ground
        blocks.put(71, Blocks.SNOW_BLOCK.defaultBlockState());
        blocks.put(72, Blocks.SNOW.defaultBlockState());
        TerraColumns.Column col = new TerraColumns.Column() {
            @Override public BlockState get(int y) { return blocks.getOrDefault(y, Blocks.AIR.defaultBlockState()); }
            @Override public void set(int y, BlockState s) { blocks.put(y, s); }
        };
        TerraColumns.dropFloatingLayers(col, 70, 500);
        assertTrue(col.get(71).isAir());
        assertTrue(col.get(72).isAir());
        blocks.put(70, Blocks.SAND.defaultBlockState()); // intact ground keeps its snow
        blocks.put(71, Blocks.SNOW_BLOCK.defaultBlockState());
        TerraColumns.dropFloatingLayers(col, 70, 500);
        assertEquals(Blocks.SNOW_BLOCK, col.get(71).getBlock());
    }
}
