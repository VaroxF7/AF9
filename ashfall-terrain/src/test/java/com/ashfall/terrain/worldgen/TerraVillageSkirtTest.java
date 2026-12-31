package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.block.SnowLayerBlock;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.AdjustmentMode;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.FootprintRegion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The skirt of a village plateau used to be a staircase of whole blocks: the smooth sand and snow layers skipped every column the structure
 * had moved (their height had no fraction), so the cut or filled ground around a village was bare 1 block steps. The layers now follow the
 * blended height. Tested with snow (same rule as the sand; the sand layer block is not registered in unit tests).
 */
class TerraVillageSkirtTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static Registry<Biome> biomeRegistry;
    private static TerraBiomeSource source;
    private static TerraChunkGenerator generator;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        biomeRegistry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(biomeRegistry.asLookup(), true);
        generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
    }

    /** Surface height in eighths of a block: a full block counts 8, each sand layer one more. */
    private static int surface8(ProtoChunk chunk, int lx, int lz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = 300; y > MIN_Y; y--) {
            BlockState s = chunk.getBlockState(p.set(lx, y, lz));
            if (s.isAir()) continue;
            if (s.getBlock() instanceof SnowLayerBlock) return 8 * y + s.getValue(SnowLayerBlock.LAYERS);
            return 8 * (y + 1);
        }
        return 0;
    }

    @Test
    void villageSkirtIsSmoothLayers() {
        long seed = 42L;
        source.initForSeed(seed);
        Random pick = new Random(seed);
        int villages = 0;
        long skirt = 0, layered = 0, steps = 0, bigSteps = 0;
        for (int n = 0; n < 40000 && villages < 12; n++) {
            ChunkPos centre = new ChunkPos(pick.nextInt(8000) - 4000, pick.nextInt(8000) - 4000);
            int cx = centre.getMiddleBlockX();
            int cz = centre.getMiddleBlockZ();
            String biome = source.getBiomeAtBlock(cx, cz).unwrapKey().map(k -> k.location().getPath()).orElse("");
            if (!biome.equals("snowy_plains")) continue;
            int natural = source.heightAt(cx, cz, SEA);
            if (natural < SEA + 6 || natural > 120) continue;
            // a plateau a few blocks below the hills (cut), or above the hollows
            int floor = natural + (villages % 2 == 0 ? -5 : 5);
            List<FootprintRegion> regions = List.of(new FootprintRegion(cx - 6, cx + 6, floor + 1, floor + 8, cz - 6, cz + 6, floor + 1,
                    AdjustmentMode.PLATEAU, false));
            ProtoChunk[][] grid = new ProtoChunk[3][3];
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    ChunkPos pos = new ChunkPos(centre.x + dx, centre.z + dz);
                    ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
                    generator.fillTerrainChunk(chunk, regions);
                    generator.buildSurface(seed, regions, chunk);
                    grid[dx + 1][dz + 1] = chunk;
                }
            }
            villages++;
            int x0 = grid[0][0].getPos().getMinBlockX();
            int z0 = grid[0][0].getPos().getMinBlockZ();
            for (int x = x0; x < x0 + 47; x++) {
                for (int z = z0; z < z0 + 47; z++) {
                    int base = TerraColumns.clampSurface(source.heightAt(x, z, SEA), MIN_Y, MIN_Y + HEIGHT - 1);
                    double w = StructureTerrainBlender.blendColumn(x, z, base, MIN_Y, MIN_Y + HEIGHT - 1, regions).blendWeight();
                    if (w <= 0.05 || w >= 0.95) continue;
                    skirt++;
                    int h = h(grid, x - x0, z - z0);
                    if (h % 8 != 0) layered++;
                    int hx = h(grid, x - x0 + 1, z - z0);
                    int hz = h(grid, x - x0, z - z0 + 1);
                    for (int o : new int[] {hx, hz}) {
                        steps++;
                        if (Math.abs(o - h) > 8) bigSteps++;
                    }
                }
            }
        }
        System.out.println("VILLAGE SKIRT villages " + villages + ", skirt columns " + skirt + ", with layers " + layered
                + ", neighbour steps over a block " + bigSteps + " of " + steps);
        assertTrue(villages >= 6, "the sample should hold snowy villages, saw " + villages);
        assertTrue(layered > skirt * 0.6, "the skirt should be smoothed with layers: " + layered + " of " + skirt);
    }

    private static int h(ProtoChunk[][] grid, int rx, int rz) {
        return surface8(grid[rx >> 4][rz >> 4], rx & 15, rz & 15);
    }
}
