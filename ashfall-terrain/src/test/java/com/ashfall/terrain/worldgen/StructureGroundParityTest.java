package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;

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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.AdjustmentMode;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.FootprintRegion;

/**
 * SeedGen's columns next to a structure must be the columns of a real chunk with that structure's foundations: the village plateau cut into hills and filled over hollows,
 * its skirt, the smooth sand and snow layers over the skirt, the cave entrances measured from the levelled ground with the rock under the pieces kept, the other structures'
 * footprints. {@link TerraColumns#buildColumn(TerraBiomeSource, Holder, int, int, int, int, int, BlockState[], int[], List)} against the chunk path with the same regions.
 */
class StructureGroundParityTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static TerraBiomeSource source;
    private static TerraChunkGenerator generator;
    private static Registry<Biome> biomeRegistry;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        biomeRegistry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(biomeRegistry, true);
        generator = new TerraChunkGenerator(source, TestBootstrap.settings(), true);
    }

    /** a village of padded plateau boxes around (cx, cz) at a floor above or below the natural ground, a mansion-like beard box and a junction next to it */
    private static List<FootprintRegion> structuresAround(int cx, int cz, int floorDelta, Random r) {
        int natural = TerraColumns.rawHeight(source, cx * 16 + 8, cz * 16 + 8, SEA);
        int floor = natural + floorDelta;
        List<FootprintRegion> regions = new ArrayList<>();
        int x0 = cx * 16 - 24, z0 = cz * 16 - 24;
        for (int i = 0; i < 9; i++) {
            int bx = x0 + r.nextInt(56), bz = z0 + r.nextInt(56);
            int w = 5 + r.nextInt(9), d = 5 + r.nextInt(9);
            regions.add(new FootprintRegion(bx - 3, bx + w + 3, floor + 1, floor + 9, bz - 3, bz + d + 3, floor + 1, AdjustmentMode.PLATEAU, false));
        }
        regions.add(new FootprintRegion(x0 + 60, x0 + 80, natural - 4, natural + 12, z0 + 5, z0 + 25, natural - 2, AdjustmentMode.BEARD_BOX, false));
        regions.add(new FootprintRegion(x0 + 20, x0 + 20, natural, natural + 3, z0 + 70, z0 + 70, natural, AdjustmentMode.BEARD_THIN, true));
        return regions;
    }

    private static ProtoChunk realChunk(long seed, int cx, int cz, List<FootprintRegion> regions, boolean caves) {
        ProtoChunk chunk = TestBootstrap.chunk(new ChunkPos(cx, cz), MIN_Y, HEIGHT, biomeRegistry);
        generator.fillTerrainChunk(chunk, regions);
        generator.buildSurface(seed, regions, chunk);
        TerraChunkGenerator.StructureGround ground = generator.structureGround(chunk.getPos(), regions);
        if (caves) {
            BlockState[][] roof = generator.snapshotStructureRoof(chunk, ground);
            generator.carveNoiseCaves(chunk, seed, false, ground);
            generator.restoreStructureRoof(chunk, ground, roof);
        }
        generator.carveMountainRivers(chunk, ground);
        generator.clearFloatingLayers(chunk, ground);
        TestBootstrap.rockLayers(chunk, source, (x, z) -> generator.groundAt(ground, x & 15, z & 15, x, z, SEA));
        return chunk;
    }

    private record Result(long columns, long reached, long badColumns, long badBlocks, TreeMap<String, Integer> kinds, List<String> samples) {}

    private static Result compare(boolean caves) {
        boolean before = TerraConfig.generateCaves;
        boolean iceBefore = TerraConfig.generateIceCaverns;
        TerraConfig.generateCaves = caves;
        // the ice caverns are carved by the real pipeline only; SeedGen (surface tiles) does not build them, so they are not part of this comparison
        TerraConfig.generateIceCaverns = false;
        try {
            BlockState[] built = new BlockState[HEIGHT];
            long columns = 0, reached = 0, badColumns = 0, badBlocks = 0;
            TreeMap<String, Integer> kinds = new TreeMap<>();
            List<String> samples = new ArrayList<>();
            for (long seed : new long[] {1L, 42L, -7777L, 987654321987L}) {
                source.initForSeed(seed);
                Random pick = new Random(seed);
                for (int n = 0; n < 14; n++) {
                    int vx = pick.nextInt(5000) - 2500, vz = pick.nextInt(5000) - 2500;
                    // villages stand on dry land (the site rules ask for it); the caves of the real pipeline need land too
                    if (TerraColumns.rawHeight(source, vx * 16 + 8, vz * 16 + 8, SEA) < SEA + 12) { n--; continue; }
                    int delta = (n % 3 == 0 ? -7 : n % 3 == 1 ? 6 : 0);
                    List<FootprintRegion> regions = structuresAround(vx, vz, delta, pick);
                    // the chunks the structures reach, and a ring of chunks around them (the skirt and the neighbours across the chunk edge)
                    for (int cx = vx - 5; cx <= vx + 5; cx++) {
                        for (int cz = vz - 5; cz <= vz + 5; cz++) {
                            ProtoChunk chunk = realChunk(seed, cx, cz, regions, caves);
                            for (int lx = 0; lx < 16; lx++) {
                                for (int lz = 0; lz < 16; lz++) {
                                    int wx = (cx << 4) + lx, wz = (cz << 4) + lz;
                                    int surface = TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null, regions);
                                    columns++;
                                    boolean reaches = StructureTerrainBlender.blendColumn(wx, wz, TerraColumns.rawHeight(source, wx, wz, SEA), MIN_Y, MIN_Y + HEIGHT - 1, regions).blendWeight() > 0;
                                    if (reaches) reached++;
                                    boolean bad = false;
                                    // with caves only the zone under the surface that SeedGen reproduces is compared (as ColumnParityTest does)
                                    int from = caves ? Math.max(MIN_Y, surface - TerraCaveField.ENTRANCE_DEPTH) : MIN_Y;
                                    for (int y = from; y < MIN_Y + HEIGHT; y++) {
                                        BlockState real = chunk.getBlockState(new BlockPos(wx, y, wz));
                                        BlockState mine = built[y - MIN_Y];
                                        if (real != mine && !(real.isAir() && mine.isAir())) {
                                            bad = true;
                                            badBlocks++;
                                            kinds.merge(real.getBlock().getDescriptionId() + " vs " + mine.getBlock().getDescriptionId() + (reaches ? " (structure)" : ""), 1, Integer::sum);
                                            if (samples.size() < 10) samples.add("seed " + seed + " x " + wx + " y " + y + " z " + wz + ": real " + real + " seedgen " + mine + " reaches " + reaches + " surface " + surface + " natural " + TerraColumns.rawHeight(source, wx, wz, SEA) + " roof " + StructureTerrainBlender.caveRoofDepth(wx, wz, surface, regions));
                                        }
                                    }
                                    if (bad) badColumns++;
                                }
                            }
                        }
                    }
                }
            }
            return new Result(columns, reached, badColumns, badBlocks, kinds, samples);
        } finally {
            TerraConfig.generateCaves = before;
            TerraConfig.generateIceCaverns = iceBefore;
        }
    }

    @Test
    void groundNextToStructuresEqualsTheRealChunks() {
        Result r = compare(false);
        System.out.println("STRUCTURE GROUND parity (no caves): columns " + r.columns + ", reached by a structure " + r.reached + ", mismatching columns " + r.badColumns + ", blocks " + r.badBlocks + " " + r.kinds);
        r.samples.forEach(s -> System.out.println("STRUCTURE GROUND sample " + s));
        assertTrue(r.reached > 5000, "the sample should hold many structure columns, saw " + r.reached);
        assertEquals(0, r.badBlocks, "SeedGen ground next to structures differs from real chunks: " + r.kinds + " " + r.samples);
    }

    @Test
    void cavesNextToStructuresEqualTheRealChunks() {
        Result r = compare(true);
        System.out.println("STRUCTURE GROUND parity (caves): columns " + r.columns + ", reached by a structure " + r.reached + ", mismatching columns " + r.badColumns + ", blocks " + r.badBlocks + " " + r.kinds);
        r.samples.forEach(s -> System.out.println("STRUCTURE GROUND sample " + s));
        assertEquals(0, r.badBlocks, "SeedGen caves next to structures differ from real chunks: " + r.kinds + " " + r.samples);
    }
}
