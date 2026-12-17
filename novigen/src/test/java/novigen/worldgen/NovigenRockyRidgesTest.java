package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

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
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import novigen.config.NovigenConfig;
import novigen.util.OpenSimplexNoise;

/**
 * Rocky Ridges, the granite skerry coast: only on plain and cold seas, a fair share of those coasts, low whalebacks that lie along one ice flow with
 * steep lee sides, mostly bare rock with soil pockets and slab lips only on gentle one-block steps, and real chunks that SeedGen rebuilds block for block.
 */
class NovigenRockyRidgesTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;
    private static final long[] SEEDS = {5807981371709050635L, 42L, -7777L};

    private static Registry<Biome> biomeRegistry;
    private static NovigenBiomeSource source;
    private static NovigenChunkGenerator generator;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        biomeRegistry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(biomeRegistry.asLookup(), true);
        generator = new NovigenChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
    }

    // ------------------------------------------------------------------ the pure terrain functions

    @Test
    void onlyOnPlainAndColdSeas() {
        OpenSimplexNoise n = new OpenSimplexNoise(3L);
        int strong = 0;
        for (int x = -20000; x < 20000; x += 97) {
            for (int z = -20000; z < 20000; z += 101) {
                for (double frozenOrWarm : new double[] {-0.9, -0.5, -0.45, 0.15, 0.3, 0.6}) {
                    assertEquals(0.0f, NovigenTerrain.rockyRidgeStrength(n, x, z, frozenOrWarm), "no rocky coast at climate " + frozenOrWarm);
                }
                float s = NovigenTerrain.rockyRidgeStrength(n, x, z, -0.2);
                assertTrue(s >= 0.0f && s <= 1.0f);
                if (s > 0.5f) strong++;
            }
        }
        assertTrue(strong > 0, "a cool sea must carry rocky coasts somewhere");
    }

    @Test
    void aboutAThirdOfTheCoolCoasts() {
        for (long seed : new long[] {11L, 12L, 13L}) {
            OpenSimplexNoise n = new OpenSimplexNoise(seed);
            int rocky = 0, total = 0;
            for (int x = -30000; x < 30000; x += 61) {
                for (int z = -30000; z < 30000; z += 67) {
                    total++;
                    if (NovigenTerrain.rockyRidgeStrength(n, x, z, -0.2) > 0.5f) rocky++;
                }
            }
            double share = (double) rocky / total;
            System.out.println("ROCKY share of cool coasts, seed " + seed + ": " + String.format("%.3f", share));
            assertTrue(share > 0.2 && share < 0.5, "rocky share of cool coasts " + share);
        }
    }

    /** Whalebacks are about twice as long along the flow (bearing 143 degrees, the step (3, 4)) as across it (the step (4, -3)). */
    @Test
    void whalebacksLieAlongTheIceFlow() {
        OpenSimplexNoise n = new OpenSimplexNoise(21L);
        double along = 0, across = 0;
        int count = 0;
        for (int x = 0; x < 12000; x += 13) {
            for (int z = 0; z < 12000; z += 17) {
                float h = NovigenTerrain.rockyRidgeRelief(n, x, z);
                along += Math.abs(NovigenTerrain.rockyRidgeRelief(n, x + 3, z + 4) - h);
                across += Math.abs(NovigenTerrain.rockyRidgeRelief(n, x + 4, z - 3) - h);
                count++;
            }
        }
        System.out.println("ROCKY mean height change over 5 blocks: along the flow " + String.format("%.3f", along / count) + ", across "
                + String.format("%.3f", across / count));
        assertTrue(across > along * 1.3, "the knobs must be longer along the flow: along " + along / count + " across " + across / count);
    }

    /** Going down-ice the ground falls in short steep steps (the lee side) and climbs back on long gentle ramps (the stoss side). */
    @Test
    void leeSidesAreSteeperThanStossSides() {
        OpenSimplexNoise n = new OpenSimplexNoise(23L);
        List<Float> up = new ArrayList<>();
        List<Float> down = new ArrayList<>();
        for (int x = 0; x < 12000; x += 7) {
            for (int z = 0; z < 12000; z += 11) {
                float d = NovigenTerrain.rockyRidgeRelief(n, x + 3, z + 4) - NovigenTerrain.rockyRidgeRelief(n, x, z);
                if (d > 0.05f) up.add(d);
                else if (d < -0.05f) down.add(-d);
            }
        }
        float upP90 = percentile(up, 0.9);
        float downP90 = percentile(down, 0.9);
        System.out.println("ROCKY 90th percentile rise over 5 blocks down-ice: stoss " + upP90 + ", lee " + downP90 + " (ramps " + up.size() + ", drops "
                + down.size() + ")");
        assertTrue(downP90 > upP90 * 1.2f, "lee drops must be steeper than stoss ramps: " + downP90 + " vs " + upP90);
        assertTrue(up.size() > down.size(), "the gentle stoss ramps must be longer than the lee drops");
    }

    /** The cracks wind and are unevenly spaced: no ruled grid (crossings along a line are far from evenly spaced) and they are a small share of the rock. */
    @Test
    void cracksWindInsteadOfFormingAGrid() {
        OpenSimplexNoise n = new OpenSimplexNoise(27L);
        long cracked = 0, total = 0;
        double cvSum = 0;
        int lines = 0;
        for (int line = 0; line < 120; line++) {
            float b0 = 37.0f * line + 11.0f;
            List<Float> crossings = new ArrayList<>();
            boolean inside = false;
            for (float a = 0.0f; a < 4000.0f; a += 0.5f) {
                boolean c = NovigenTerrain.rockyCracks(n, a, b0) > 0.3f;
                total++;
                if (c) cracked++;
                if (c && !inside) crossings.add(a);
                inside = c;
            }
            if (crossings.size() < 4) continue;
            double[] gaps = new double[crossings.size() - 1];
            double mean = 0;
            for (int i = 0; i < gaps.length; i++) { gaps[i] = crossings.get(i + 1) - crossings.get(i); mean += gaps[i]; }
            mean /= gaps.length;
            double var = 0;
            for (double g : gaps) var += (g - mean) * (g - mean);
            cvSum += Math.sqrt(var / gaps.length) / mean;
            lines++;
        }
        double share = (double) cracked / total, cv = cvSum / Math.max(1, lines);
        System.out.println("ROCKY cracks: share of ground " + String.format("%.3f", share) + ", spacing variation " + String.format("%.2f", cv) + " over " + lines + " lines");
        assertTrue(share > 0.02 && share < 0.12, "crack share " + share);
        assertTrue(cv > 0.6, "cracks must be unevenly spaced, spacing variation " + cv);
    }

    @Test
    void reliefIsLowRockWithClefts() {
        OpenSimplexNoise n = new OpenSimplexNoise(25L);
        float max = 0;
        double sum = 0;
        int count = 0, bare = 0;
        for (int x = 0; x < 8000; x += 5) {
            for (int z = 0; z < 8000; z += 7) {
                float r = NovigenTerrain.rockyRidgeRelief(n, x, z);
                max = Math.max(max, r);
                sum += r;
                count++;
                if (r < 0.5f) bare++;
            }
        }
        System.out.println("ROCKY relief max " + max + " mean " + sum / count + " flat share " + (double) bare / count);
        assertTrue(max <= 13.0f, "whalebacks stay low, max " + max);
        assertTrue(sum / count > 2.0 && sum / count < 8.0, "mean relief " + sum / count);
        assertTrue(bare < count / 2, "most of the coast is knobs, not flats");
    }

    // ------------------------------------------------------------------ the biome, heights and surface in a world

    /** Columns of the Rocky Ridges biome found on a coarse grid around spawn, per seed, with how far they are from the coast. */
    private static List<int[]> rockyColumns(long seed, int max) {
        source.initForSeed(seed);
        List<int[]> found = new ArrayList<>();
        for (int x = -12000; x < 12000 && found.size() < max; x += 23) {
            for (int z = -12000; z < 12000 && found.size() < max; z += 29) {
                if (!NovigenRockyRidges.is(source.getBiomeAtBlock(x, z))) continue;
                found.add(new int[] {x, z, Math.round(coastDist(x, z))});
            }
        }
        return found;
    }

    private static float coastDist(int x, int z) {
        return NovigenTerrain.effectiveCoast(source.getTerrainNoise(),
                NovigenTerrain.continentValue(source.getContinents(), x + NovigenConfig.landmassOffsetX, z + NovigenConfig.landmassOffsetZ), x, z);
    }

    @Test
    void theBiomeSitsOnCoolCoastsAndStaysLow() {
        for (long seed : SEEDS) {
            List<int[]> cols = rockyColumns(seed, 6000);
            assertTrue(cols.size() > 300, "seed " + seed + " should have Rocky Ridges near spawn, found " + cols.size());
            int land = 0, water = 0, skerry = 0, high = 0, maxH = Integer.MIN_VALUE;
            for (int[] c : cols) {
                double temp = source.climateAt(c[0], c[1])[0];
                assertTrue(temp > -0.44 && temp < 0.14, "Rocky Ridges at climate " + temp);
                assertTrue(c[2] > -NovigenTerrain.SKERRY_REACH - 1 && c[2] < 161, "Rocky Ridges " + c[2] + " blocks from the coast");
                int h = source.heightAt(c[0], c[1], SEA);
                if (h >= SEA) land++;
                else water++;
                if (c[2] < 0 && h >= SEA) skerry++;
                if (h > SEA + 20) high++;
                maxH = Math.max(maxH, h);
            }
            System.out.println("ROCKY seed " + seed + ": columns " + cols.size() + " land " + land + " water " + water + " skerry " + skerry + " above sea+20 "
                    + high + " highest " + (maxH - SEA) + " above sea");
            assertTrue(land > cols.size() / 4 && water > cols.size() / 10, "a rocky coast is rock and water: land " + land + " water " + water);
            assertTrue(skerry > 0, "the sea strip must hold skerries");
            assertTrue(high < cols.size() / 10, "the coast stays low: " + high + " of " + cols.size() + " columns more than 20 above the sea");
        }
    }

    @Test
    void surfaceIsMostlyBareRockWithSoilPocketsAndSlabLips() {
        NovigenRockyRidges.Palette p = NovigenRockyRidges.palette();
        Set<net.minecraft.world.level.block.Block> rocks = new LinkedHashSet<>(Arrays.asList(p.granite.getBlock(), p.gneiss.getBlock(),
                p.rhyolite.getBlock(), p.quartzite.getBlock(), p.cobble.getBlock(), p.phyllite.getBlock(), p.basalt.getBlock()));
        BlockState[] built = new BlockState[HEIGHT];
        TreeMap<String, Integer> tops = new TreeMap<>();
        int land = 0, rock = 0, soil = 0, slabs = 0, steepSlabs = 0;
        for (long seed : SEEDS) {
            List<int[]> cols = rockyColumns(seed, 20000);
            for (int[] c : cols) {
                // every column of a 5x5 patch around each grid hit, so steps and their neighbours are seen together
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        int wx = c[0] + dx, wz = c[1] + dz;
                        // the neighbouring biome's columns too: its surface blend can paint Rocky Ridges ground (and slabs) a few blocks past the border
                        boolean rockyBiome = NovigenRockyRidges.is(source.getBiomeAtBlock(wx, wz));
                        int ground = NovigenColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                        if (ground < SEA) continue;
                        if (rockyBiome) land++;
                        int gi = ground - MIN_Y;
                        BlockState top = built[gi];
                        BlockState over = built[gi + 1];
                        // plain natural granite only: never the smooth (polished) granite or its slab, which read as crafted blocks
                        for (int y = Math.max(0, gi - 16); y <= gi + 1; y++) {
                            assertFalse(built[y].is(Blocks.POLISHED_GRANITE) || built[y].is(Blocks.POLISHED_GRANITE_SLAB),
                                    "smooth granite at " + wx + "," + (y + MIN_Y) + "," + wz + " seed " + seed + ": " + built[y]);
                        }
                        if (over.getBlock() instanceof SlabBlock) {
                            slabs++;
                            assertEquals(p.slabOf(top), over, "a slab lip is the slab of the rock under it at " + wx + "," + wz + " seed " + seed + " top " + top + " ground " + ground
                                    + " below " + built[gi - 1] + " surface biome " + NovigenColumns.biomeId(source.getBiomeAtBlock(wx, wz)));
                            int raw = NovigenColumns.rawHeight(source, wx, wz, SEA);
                            boolean step = false;
                            for (int[] o : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                                int d = NovigenColumns.rawHeight(source, wx + o[0], wz + o[1], SEA) - raw;
                                assertTrue(d > -2 && d < 2, "slab lip next to a step of " + d + " at " + wx + "," + wz);
                                if (d == 1) step = true;
                            }
                            assertTrue(step, "slab lip without a one block step at " + wx + "," + wz);
                            if (NovigenRockyRidges.gradient(source, wx, wz, SEA) >= NovigenRockyRidges.SLAB_MAX_GRADIENT) steepSlabs++;
                        }
                        if (!rockyBiome) continue;
                        tops.merge(top.getBlock().getDescriptionId(), 1, Integer::sum);
                        if (rocks.contains(top.getBlock())) rock++;
                        else if (top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.PODZOL) || top.is(Blocks.COARSE_DIRT) || top.is(Blocks.MOSS_BLOCK)) soil++;
                    }
                }
            }
        }
        System.out.println("ROCKY surface: land columns " + land + " rock " + rock + " soil/moss " + soil + " slab lips " + slabs + " tops " + tops);
        assertTrue(land > 5000, "the sample should hold Rocky Ridges land, saw " + land);
        assertEquals(0, steepSlabs, "slab lips only on gentle ramps");
        assertTrue(rock > land / 2, "mostly bare rock: " + rock + " of " + land);
        assertTrue(soil > land / 20 && soil < land / 2, "soil pockets, not a lawn: " + soil + " of " + land);
        assertTrue(slabs > land / 200, "the ramps should get slab lips: " + slabs + " of " + land);
    }

    // ------------------------------------------------------------------ SeedGen parity on rocky coasts

    private static StructureManager noStructures() {
        return new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, java.util.function.Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(SectionPos pos, Structure structure) {
                return List.of();
            }
        };
    }

    /** The chunks of the first rocky columns found (one per chunk, up to {@code max}), so the comparison runs where this biome is. */
    private static List<ChunkPos> rockyChunks(long seed, int max) {
        Set<Long> seen = new LinkedHashSet<>();
        List<ChunkPos> out = new ArrayList<>();
        for (int[] c : rockyColumns(seed, 20000)) {
            ChunkPos cp = new ChunkPos(c[0] >> 4, c[1] >> 4);
            if (seen.add(cp.toLong()) && seen.size() % 3 == 1) out.add(cp);
            if (out.size() >= max) break;
        }
        return out;
    }

    @Test
    void realChunksEqualSeedGenOnRockyCoasts() {
        BlockState[] built = new BlockState[HEIGHT];
        long columns = 0, rockyCols = 0, bad = 0;
        List<String> samples = new ArrayList<>();
        for (long seed : SEEDS) {
            for (ChunkPos cp : rockyChunks(seed, 30)) {
                source.initForSeed(seed);
                ProtoChunk chunk = new ProtoChunk(cp, UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
                generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
                generator.buildSurface(seed, chunk);
                generator.carveMountainRivers(chunk);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int wx = cp.getMinBlockX() + lx, wz = cp.getMinBlockZ() + lz;
                        NovigenColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                        columns++;
                        if (NovigenRockyRidges.is(source.getBiomeAtBlock(wx, wz))) rockyCols++;
                        for (int i = 0; i < HEIGHT; i++) {
                            BlockState real = chunk.getBlockState(new BlockPos(wx, MIN_Y + i, wz));
                            if (real != built[i]) {
                                bad++;
                                if (samples.size() < 10) samples.add("seed " + seed + " " + wx + "," + (MIN_Y + i) + "," + wz + " real " + real + " seedgen " + built[i]);
                            }
                        }
                    }
                }
            }
        }
        System.out.println("ROCKY parity: columns " + columns + " (Rocky Ridges " + rockyCols + "), mismatching blocks " + bad);
        samples.forEach(s -> System.out.println("ROCKY parity sample " + s));
        assertTrue(rockyCols > 10000, "the sample should be mostly Rocky Ridges, saw " + rockyCols);
        assertEquals(0, bad, "SeedGen differs from the real chunks on rocky coasts: " + samples);
    }

    /** With caves on, the zone SeedGen shows under the surface (cave mouths, and the slab lips they take away) matches too. */
    @Test
    void cavesUnderRockyCoastsMatchSeedGen() {
        boolean before = NovigenConfig.generateCaves;
        NovigenConfig.generateCaves = true;
        try {
            BlockState[] built = new BlockState[HEIGHT];
            long bad = 0;
            for (long seed : SEEDS) {
                for (ChunkPos cp : rockyChunks(seed, 12)) {
                    source.initForSeed(seed);
                    ProtoChunk chunk = new ProtoChunk(cp, UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
                    generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
                    generator.buildSurface(seed, chunk);
                    generator.carveNoiseCaves(chunk, seed, false);
                    generator.carveMountainRivers(chunk);
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int wx = cp.getMinBlockX() + lx, wz = cp.getMinBlockZ() + lz;
                            int surface = NovigenColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                            for (int y = Math.max(MIN_Y, surface - NovigenCaveField.ENTRANCE_DEPTH); y < MIN_Y + HEIGHT; y++) {
                                BlockState real = chunk.getBlockState(new BlockPos(wx, y, wz));
                                if (real != built[y - MIN_Y] && !(real.isAir() && built[y - MIN_Y].isAir())) bad++;
                            }
                        }
                    }
                }
            }
            assertEquals(0, bad, "SeedGen caves differ from real chunks on rocky coasts");
        } finally {
            NovigenConfig.generateCaves = before;
        }
    }

    private static float percentile(List<Float> values, double q) {
        float[] a = new float[values.size()];
        for (int i = 0; i < a.length; i++) a[i] = values.get(i);
        Arrays.sort(a);
        return a.length == 0 ? 0.0f : a[(int) Math.min(a.length - 1, Math.floor(q * a.length))];
    }
}
