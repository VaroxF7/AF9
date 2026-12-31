package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.ashfall.terrain.TerraHotSpringBlocks;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hot Springs: where the biome lies, that its lakes hold their water (also against caves), show every band, and are the same in a chunk and in SeedGen. */
class TerraHotSpringsTest {
    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63, MIN_Y = -96, HEIGHT = 608;
    private static Registry<Biome> registry;
    private static TerraBiomeSource source;
    private static List<TerraHotSprings.Spring> springs;
    private static int hot, land, besideSpruce;
    private static boolean cavesBefore;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        cavesBefore = TerraConfig.generateCaves;
        TerraConfig.generateCaves = true;
        registry = ColumnParityTest.moddedBiomes(false);
        source = new TerraBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
        Set<TerraHotSprings.Spring> found = new HashSet<>();
        // several continents: a single one can be warm all over
        for (int x = -15000; x < 15000; x += 100) {
            for (int z = -15000; z < 15000; z += 100) {
                Holder<Biome> biome = source.getBiomeAtBlock(x, z);
                if (TerraColumns.biomeId(biome).contains("ocean")) continue;
                land++;
                if (!TerraHotSprings.is(biome)) continue;
                hot++;
                boolean spruce = false;
                for (int r = 100; r <= 900 && !spruce; r += 100) {
                    for (int a = 0; a < 8 && !spruce; a++) {
                        String id = TerraColumns.biomeId(source.getBiomeAtBlock(x + (int) (r * Math.cos(a * Math.PI / 4)), z + (int) (r * Math.sin(a * Math.PI / 4))));
                        spruce = id.contains("taiga") || id.contains("fir_") || id.contains("coniferous") || id.contains("pine");
                    }
                }
                if (spruce) besideSpruce++;
                TerraHotSprings.Spring lake = source.hotSprings().lake(Math.floorDiv(x, TerraHotSprings.CELL), Math.floorDiv(z, TerraHotSprings.CELL), SEA);
                if (lake != null) found.add(lake);
                TerraHotSprings.Spring small = source.hotSprings().small(Math.floorDiv(x, TerraHotSprings.SMALL_CELL), Math.floorDiv(z, TerraHotSprings.SMALL_CELL), SEA);
                if (small != null) found.add(small);
            }
        }
        springs = new ArrayList<>(found);
        springs.sort(java.util.Comparator.comparingDouble((TerraHotSprings.Spring s) -> -s.r()).thenComparingInt(TerraHotSprings.Spring::x));
    }

    @AfterAll
    static void restore() {
        TerraConfig.generateCaves = cavesBefore;
    }

    private static List<TerraHotSprings.Spring> lakes() {
        return springs.stream().filter(s -> s.kind() == TerraHotSprings.Kind.LAKE).toList();
    }

    @Test
    void liesInTheSpruceCountryAndIsNeitherRareNorEverywhere() {
        System.out.println("Hot Springs columns " + hot + " of " + land + " on land, spruce near " + besideSpruce + ", lakes " + lakes().size() + ", springs " + springs.size());
        assertTrue(hot > land * 0.005, "too rare: " + hot + " of " + land);
        assertTrue(hot < land * 0.03, "too common: " + hot + " of " + land);
        assertTrue(besideSpruce > hot * 0.7, "spruce forests should be near: " + besideSpruce + " of " + hot);
        assertTrue(lakes().size() >= 8, "too few lakes: " + lakes().size());
        assertTrue(springs.stream().anyMatch(s -> s.kind() == TerraHotSprings.Kind.POOL));
        assertTrue(springs.stream().anyMatch(s -> s.kind() == TerraHotSprings.Kind.GEYSER));
    }

    @Test
    void waterStaysInEverySpring() {
        int water = 0;
        for (TerraHotSprings.Spring s : springs) {
            int reach = (int) Math.ceil(s.reach()) + 2;
            for (int x = s.x() - reach; x <= s.x() + reach; x++) {
                for (int z = s.z() - reach; z <= s.z() + reach; z++) {
                    int level = source.springWaterAt(x, z, SEA);
                    if (level == Integer.MIN_VALUE) continue;
                    water++;
                    int bed = source.heightAt(x, z, SEA);
                    assertTrue(bed < level, "no water over the bed at " + x + "," + z);
                    assertTrue(bed > SEA, "bed at sea level at " + x + "," + z);
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int there = source.springWaterAt(x + d[0], z + d[1], SEA);
                        int side = there == Integer.MIN_VALUE ? source.heightAt(x + d[0], z + d[1], SEA) : there;
                        assertTrue(side >= level, "water at " + level + " runs out at " + x + "," + z + " to " + side + ", spring " + s);
                    }
                }
            }
        }
        assertTrue(water > 20000, "little water: " + water);
    }

    @Test
    void riversAndTheirCavesKeepAwayFromEverySpring() {
        int nearest = Integer.MAX_VALUE;
        for (TerraHotSprings.Spring s : springs) {
            int reach = (int) Math.ceil(s.reach());
            for (int x = s.x() - reach; x <= s.x() + reach; x++) {
                for (int z = s.z() - reach; z <= s.z() + reach; z++) {
                    if (!s.reaches(x, z)) continue;
                    TerraRivers.Sample river = TerraRivers.at(source.getTerrainNoise(), source.getContinents(), x, z);
                    nearest = Math.min(nearest, Math.round(river.bank()));
                    assertTrue(river.bank() > 0.0f, "a river runs through " + s + " at " + x + "," + z);
                    assertTrue(river.tunnel() <= 0.03f || river.bank() >= TerraColumns.MOUNTAIN_RIVER_REACH, "a river cave reaches " + s + " at " + x + "," + z);
                }
            }
        }
        System.out.println("Hot Springs nearest river bank " + nearest);
    }

    @Test
    void everyBandShowsAndLayoutIsTheSameForAFreshSource() {
        TerraHotSpringBlocks.Palette p = TerraHotSpringBlocks.palette();
        Map<Block, Integer> tops = new HashMap<>();
        BlockState[] built = new BlockState[HEIGHT];
        TerraBiomeSource fresh = new TerraBiomeSource(registry.asLookup(), true);
        fresh.initForSeed(SEED);
        for (TerraHotSprings.Spring s : lakes().subList(0, 3)) {
            assertEquals(s, fresh.hotSprings().at(s.x(), s.z(), SEA));
            int r = (int) s.r() + 10;
            for (int x = s.x() - r; x <= s.x() + r; x += 2) {
                for (int z = s.z() - r; z <= s.z() + r; z += 2) {
                    int ground = TerraColumns.buildColumn(source, null, x, z, MIN_Y, HEIGHT, SEA, built, null);
                    tops.merge(built[ground - MIN_Y].getBlock(), 1, Integer::sum);
                }
            }
        }
        System.out.println("Hot Springs ground " + tops);
        for (BlockState band : List.of(p.yellow(), p.amber(), p.orange(), p.rust(), p.ochre(), p.geyserite(), Blocks.SMOOTH_BASALT.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState())) {
            assertTrue(tops.getOrDefault(band.getBlock(), 0) > 30, "hardly any " + band + " in " + tops);
        }
    }

    @Test
    void chunksEqualSeedGenAndCarversDoNotDrainTheWater() {
        TerraChunkGenerator generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
        BlockState[] built = new BlockState[HEIGHT];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bad = 0, water = 0, checked = 0;
        String sample = "";
        for (TerraHotSprings.Spring s : springs.subList(0, Math.min(40, springs.size()))) {
            for (int k = 0; k < (s.r() > 30 ? 3 : 1); k++) {
                ProtoChunk chunk = new ProtoChunk(new ChunkPos((s.x() >> 4) + k * 2, (s.z() >> 4) - k), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), registry, null);
                generator.fillFromNoise(Runnable::run, Blender.empty(), null, ColumnParityTest.noStructures(), chunk).join();
                generator.buildSurface(SEED, chunk);
                TerraChunkGenerator.StructureGround ground = generator.structureGround(chunk.getPos(), List.of());
                BlockState[][] roof = generator.snapshotStructureRoof(chunk, ground);
                // a ravine straight through the spring: everything from the surface to ten blocks under it
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 6; lz < 9; lz++) {
                        int level = source.springWaterAt(chunk.getPos().getMinBlockX() + lx, chunk.getPos().getMinBlockZ() + lz, SEA);
                        for (int y = level; level != Integer.MIN_VALUE && y > level - 12; y--) chunk.setBlockState(p.set(lx, y, lz), Blocks.CAVE_AIR.defaultBlockState(), false);
                    }
                }
                generator.carveNoiseCaves(chunk, SEED, false, ground);
                generator.restoreStructureRoof(chunk, ground, roof);
                generator.refillSprings(chunk, ground);
                generator.carveMountainRivers(chunk);
                generator.clearFloatingLayers(chunk);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int wx = chunk.getPos().getMinBlockX() + lx, wz = chunk.getPos().getMinBlockZ() + lz;
                        int surface = TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                        checked++;
                        for (int y = surface - 10; y < surface + 30; y++) {
                            BlockState real = chunk.getBlockState(p.set(wx, y, wz));
                            if (real.is(Blocks.WATER)) water++;
                            if (real != built[y - MIN_Y] && !(real.isAir() && built[y - MIN_Y].isAir()) && bad++ == 0) sample = wx + "," + y + "," + wz + " " + real + " vs " + built[y - MIN_Y];
                        }
                    }
                }
            }
        }
        System.out.println("Hot Springs chunk columns " + checked + " water blocks " + water + " differing blocks " + bad + " " + sample);
        assertEquals(0, bad, "chunk and SeedGen differ: " + sample);
        assertTrue(water > 3000, "the sample should hold water: " + water);
    }
}
