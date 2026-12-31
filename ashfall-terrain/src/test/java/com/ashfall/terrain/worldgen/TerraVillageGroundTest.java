package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.AdjustmentMode;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.FootprintRegion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Villages are levelled onto one ground height (a plateau cut into hills and filled over hollows). The caves must be measured from that levelled
 * ground and keep solid rock under it: measured from the old natural height, the village floor had big caves a few blocks under it and the
 * lifted ground beside a village was hollow.
 */
class TerraVillageGroundTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static Registry<Biome> biomeRegistry;
    private static TerraBiomeSource source;
    private static TerraChunkGenerator generator;
    private boolean cavesBefore;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        biomeRegistry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(biomeRegistry.asLookup(), true);
        generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
    }

    @BeforeEach
    void cavesOn() {
        cavesBefore = TerraConfig.generateCaves; // other test classes switch caves off and leave it so
        TerraConfig.generateCaves = true;
    }

    @AfterEach
    void restoreCaves() {
        TerraConfig.generateCaves = cavesBefore;
    }

    private static StructureManager noStructures() {
        return new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(SectionPos pos, Structure structure) {
                return List.of();
            }
        };
    }

    /** A natural chunk, then reshaped to the levelled ground of {@code ground} (cut down or filled up), as fillFromNoise fills it with a village. */
    private static ProtoChunk levelledChunk(ChunkPos pos, long seed, TerraChunkGenerator.StructureGround ground) {
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
        generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
        generator.buildSurface(seed, chunk);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int natural = source.heightAt(pos.getMinBlockX() + lx, pos.getMinBlockZ() + lz, SEA);
                int level = ground.surfaceAt(lx, lz);
                for (int y = Math.min(natural, level) + 1; y <= Math.max(natural, level) + 3; y++) {
                    chunk.setBlockState(p.set(lx, y, lz), y <= level ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), false);
                }
            }
        }
        return chunk;
    }

    @Test
    void cavesKeepSolidRockUnderTheLevelledVillageGround() {
        long seed = 42L;
        source.initForSeed(seed);
        Random pick = new Random(seed);
        int chunks = 0;
        long oldRuleHoles = 0;
        long carvedIntoRoof = 0;
        for (int n = 0; n < 3000 && chunks < 30; n++) {
            ChunkPos pos = new ChunkPos(pick.nextInt(4000) - 2000, pick.nextInt(4000) - 2000);
            int[] natural = new int[256];
            for (int i = 0; i < 256; i++) natural[i] = source.heightAt(pos.getMinBlockX() + (i >> 4), pos.getMinBlockZ() + (i & 15), SEA);
            int[] sorted = natural.clone();
            Arrays.sort(sorted);
            int median = sorted[128];
            if (sorted[0] < SEA + 4 || median < SEA + 20 || median > 200) continue; // dry land, so the caves are carved at all
            chunks++;
            for (int dy : new int[] {-10, 10}) {
                int villageFloor = median + dy; // top block of the levelled ground
                List<FootprintRegion> regions = List.of(new FootprintRegion(pos.getMinBlockX() - 3, pos.getMaxBlockX() + 3, villageFloor + 1,
                        villageFloor + 10, pos.getMinBlockZ() - 3, pos.getMaxBlockZ() + 3, villageFloor + 1, AdjustmentMode.PLATEAU, false));
                TerraChunkGenerator.StructureGround ground = generator.structureGround(pos, regions);
                for (int i = 0; i < 256; i++) {
                    assertEquals(villageFloor, ground.surface()[i], "the plateau holds every column at the village floor");
                    assertTrue(ground.roof()[i] >= StructureTerrainBlender.STRUCTURE_CAVE_ROOF, "full rock roof under a village piece (a Highland Savanna wall may add more)");
                }

                // the old rule: caves measured from the natural height
                ProtoChunk old = levelledChunk(pos, seed, ground);
                generator.carveNoiseCaves(old, seed, false);
                oldRuleHoles += airUnder(old, ground);

                ProtoChunk chunk = levelledChunk(pos, seed, ground);
                BlockState[][] roof = generator.snapshotStructureRoof(chunk, ground);
                generator.carveNoiseCaves(chunk, seed, false, ground);
                carvedIntoRoof += airUnder(chunk, ground);
                generator.restoreStructureRoof(chunk, ground, roof);
                assertEquals(0, airUnder(chunk, ground), "rock under the village floor at chunk " + pos + " (dy " + dy + ")");
            }
        }
        System.out.println("VILLAGE GROUND chunks " + chunks + ", old-rule cave blocks under the floor " + oldRuleHoles
                + ", entrance blocks put back " + carvedIntoRoof);
        assertTrue(chunks >= 15, "the sample should hold land chunks, saw " + chunks);
        // without the fix (caves measured from the natural height, nothing put back) the rock under the village floor was hollow
        assertTrue(oldRuleHoles > 1000, "the sample should show the old holes under the village floor, saw " + oldRuleHoles);
        assertTrue(carvedIntoRoof > 0, "the sample should hold cave entrances that reach the village floor, saw " + carvedIntoRoof);
    }

    /** Air or fluid in the rock roof under the levelled ground. */
    private static long airUnder(ProtoChunk chunk, TerraChunkGenerator.StructureGround ground) {
        long n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int top = ground.surfaceAt(lx, lz);
                for (int k = 0; k < ground.roofAt(lx, lz); k++) {
                    BlockState s = chunk.getBlockState(p.set(lx, top - k, lz));
                    if (s.isAir() || s.is(Blocks.WATER) || s.is(Blocks.LAVA)) n++;
                }
            }
        }
        return n;
    }
}

