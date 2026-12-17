package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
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

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Snowy plains must carry smooth snow: layers of one to seven eighths on the snow block (and a whole block with a layer on it where the ground
 * swells), not only whole snow blocks. Two things took them away in the game, one of which only a real world shows: the game's
 * {@code freeze_top_layer} feature replaces every snow layer under the sky with a one-layer snow (every snowy column ended as the same one eighth over
 * a block), so {@link NovigenSnowCleanup#remember} / {@link NovigenSnowCleanup#restore} put the surface rules' layers back after the biome features.
 */
class NovigenSnowyPlainsLayersTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static Registry<Biome> registry;
    private static NovigenBiomeSource source;
    private static NovigenChunkGenerator generator;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
        generator = new NovigenChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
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

    private static ProtoChunk realChunk(long seed, int cx, int cz) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), registry, null);
        generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
        generator.buildSurface(seed, chunk);
        return chunk;
    }

    /** the lower corners of 32x32 block areas that are snowy plains throughout, found by walking the map (a few per seed) */
    private static List<int[]> snowyPlainsAreas(long seed, int wanted) {
        source.initForSeed(seed);
        List<int[]> found = new ArrayList<>();
        for (int gx = -12000; gx <= 12000 && found.size() < wanted; gx += 128) {
            for (int gz = -12000; gz <= 12000 && found.size() < wanted; gz += 128) {
                if (!source.getBiomeAtBlock(gx, gz).is(Biomes.SNOWY_PLAINS)) continue;
                int x0 = gx & ~15;
                int z0 = gz & ~15;
                boolean all = true;
                for (int dx = 0; dx < 32 && all; dx += 4) {
                    for (int dz = 0; dz < 32 && all; dz += 4) {
                        all = source.getBiomeAtBlock(x0 + dx, z0 + dz).is(Biomes.SNOWY_PLAINS) && source.heightAt(x0 + dx, z0 + dz, SEA) >= SEA + 1;
                    }
                }
                if (all) found.add(new int[] {x0, z0});
            }
        }
        return found;
    }

    private static int ground(int wx, int wz) {
        return NovigenColumns.clampSurface(source.heightAt(wx, wz, SEA), MIN_Y, MIN_Y + HEIGHT - 1);
    }

    private static int layersOf(BlockState s) {
        return s.is(Blocks.SNOW) ? s.getValue(SnowLayerBlock.LAYERS) : 0;
    }

    @Test
    void snowyPlainsColumnsCarryLayersOfAllThicknesses() {
        long[] seeds = {1L, 42L, 5807981371709050635L};
        BlockState[] built = new BlockState[HEIGHT];
        long snowColumns = 0;
        long layered = 0;
        TreeMap<Integer, Integer> thickness = new TreeMap<>();
        long areas = 0;
        for (long seed : seeds) {
            for (int[] area : snowyPlainsAreas(seed, 3)) {
                areas++;
                for (int dx = 0; dx < 32; dx++) {
                    for (int dz = 0; dz < 32; dz++) {
                        int wx = area[0] + dx;
                        int wz = area[1] + dz;
                        NovigenColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                        int g = ground(wx, wz);
                        if (!built[g - MIN_Y].is(Blocks.SNOW_BLOCK)) continue;
                        snowColumns++;
                        BlockState above = built[g + 1 - MIN_Y];
                        BlockState top = above.is(Blocks.SNOW_BLOCK) ? built[g + 2 - MIN_Y] : above;
                        if (layersOf(top) > 0) {
                            layered++;
                            thickness.merge(layersOf(top), 1, Integer::sum);
                        }
                    }
                }
            }
        }
        System.out.println("SNOWY PLAINS areas " + areas + " snow columns " + snowColumns + " with layers " + layered + " thickness " + thickness);
        assertTrue(areas >= 3, "snowy plains areas should be found, saw " + areas);
        assertTrue(snowColumns > 2000, "the sample should hold many snow columns, saw " + snowColumns);
        assertTrue(layered > snowColumns * 6 / 10, "most of the snow of a snowy plain should carry layers: " + layered + " of " + snowColumns);
        for (int n = 1; n <= 7; n++) {
            assertTrue(thickness.getOrDefault(n, 0) > snowColumns / 100, "layers of " + n + " eighths should occur on the plain: " + thickness);
        }
    }

    @Test
    void realSnowyPlainsChunksCarryLayers() {
        long seed = 5807981371709050635L;
        long snowColumns = 0;
        long thick = 0;
        for (int[] area : snowyPlainsAreas(seed, 2)) {
            for (int cx = area[0] >> 4; cx < (area[0] >> 4) + 2; cx++) {
                for (int cz = area[1] >> 4; cz < (area[1] >> 4) + 2; cz++) {
                    ProtoChunk chunk = realChunk(seed, cx, cz);
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int wx = (cx << 4) + lx;
                            int wz = (cz << 4) + lz;
                            int g = ground(wx, wz);
                            if (!chunk.getBlockState(new BlockPos(wx, g, wz)).is(Blocks.SNOW_BLOCK)) continue;
                            snowColumns++;
                            if (layersOf(chunk.getBlockState(new BlockPos(wx, g + 1, wz))) > 1
                                    || layersOf(chunk.getBlockState(new BlockPos(wx, g + 2, wz))) > 1) thick++;
                        }
                    }
                }
            }
        }
        assertTrue(snowColumns > 500, "the sample should hold snow columns, saw " + snowColumns);
        assertTrue(thick > snowColumns / 2, "real snowy plains chunks should carry layers of 2+ eighths: " + thick + " of " + snowColumns);
    }

    /** what the game's freeze_top_layer feature does to a column of the snowy plains: its top snow layer becomes a one-layer snow */
    private static void freeze(ProtoChunk chunk, int wx, int wz, int g) {
        BlockPos second = new BlockPos(wx, g + 2, wz);
        BlockPos first = new BlockPos(wx, g + 1, wz);
        if (chunk.getBlockState(second).is(Blocks.SNOW)) chunk.setBlockState(second, Blocks.SNOW.defaultBlockState(), false);
        else if (chunk.getBlockState(first).is(Blocks.SNOW)) chunk.setBlockState(first, Blocks.SNOW.defaultBlockState(), false);
    }

    @Test
    void theSmoothSnowComesBackAfterTheFreezeFeatureOverwroteIt() {
        long seed = 5807981371709050635L;
        int[] area = snowyPlainsAreas(seed, 1).get(0);
        int cx = area[0] >> 4;
        int cz = area[1] >> 4;
        ProtoChunk chunk = realChunk(seed, cx, cz);
        int x0 = cx << 4;
        int z0 = cz << 4;
        int minZ = z0;
        NovigenSnowCleanup.Layers layers = NovigenSnowCleanup.remember(chunk, i -> ground(x0 + (i >> 4), minZ + (i & 15)));

        BlockState[][] before = new BlockState[256][2];
        int thick = 0;
        for (int i = 0; i < 256; i++) {
            int wx = x0 + (i >> 4);
            int wz = z0 + (i & 15);
            int g = ground(wx, wz);
            before[i][0] = chunk.getBlockState(new BlockPos(wx, g + 1, wz));
            before[i][1] = chunk.getBlockState(new BlockPos(wx, g + 2, wz));
            if (layersOf(before[i][0]) > 1 || layersOf(before[i][1]) > 1) thick++;
        }
        assertTrue(thick > 60, "the chunk should have smooth snow to lose, saw " + thick + " thick columns");
        assertTrue(!layers.isEmpty());

        for (int i = 0; i < 256; i++) freeze(chunk, x0 + (i >> 4), z0 + (i & 15), ground(x0 + (i >> 4), z0 + (i & 15)));
        int flat = 0;
        for (int i = 0; i < 256; i++) {
            int g = ground(x0 + (i >> 4), z0 + (i & 15));
            BlockState a = chunk.getBlockState(new BlockPos(x0 + (i >> 4), g + 1, z0 + (i & 15)));
            BlockState b = chunk.getBlockState(new BlockPos(x0 + (i >> 4), g + 2, z0 + (i & 15)));
            if ((layersOf(before[i][0]) > 1 || layersOf(before[i][1]) > 1) && (layersOf(a) == 1 || layersOf(b) == 1)) flat++;
        }
        assertEquals(thick, flat, "the freeze simulation should flatten every thick column");

        NovigenSnowCleanup.restore(chunk, layers);
        for (int i = 0; i < 256; i++) {
            int wx = x0 + (i >> 4);
            int wz = z0 + (i & 15);
            int g = ground(wx, wz);
            assertSame(before[i][0], chunk.getBlockState(new BlockPos(wx, g + 1, wz)), "block over the ground at " + wx + "," + wz);
            assertSame(before[i][1], chunk.getBlockState(new BlockPos(wx, g + 2, wz)), "second block over the ground at " + wx + "," + wz);
        }
    }

    @Test
    void whatTheFeaturesChangedIsLeftAlone() {
        long seed = 5807981371709050635L;
        int[] area = snowyPlainsAreas(seed, 1).get(0);
        int cx = area[0] >> 4;
        int cz = area[1] >> 4;
        ProtoChunk chunk = realChunk(seed, cx, cz);
        int x0 = cx << 4;
        int z0 = cz << 4;
        NovigenSnowCleanup.Layers layers = NovigenSnowCleanup.remember(chunk, i -> ground(x0 + (i >> 4), z0 + (i & 15)));
        // three thick, single-layer-block columns: one a tree stands in, one whose ground became ice, one plain
        List<int[]> picks = new ArrayList<>();
        for (int i = 0; i < 256 && picks.size() < 3; i++) {
            int g = ground(x0 + (i >> 4), z0 + (i & 15));
            BlockState a = chunk.getBlockState(new BlockPos(x0 + (i >> 4), g + 1, z0 + (i & 15)));
            if (layersOf(a) > 2 && chunk.getBlockState(new BlockPos(x0 + (i >> 4), g, z0 + (i & 15))).is(Blocks.SNOW_BLOCK)) picks.add(new int[] {x0 + (i >> 4), z0 + (i & 15), g});
        }
        assertEquals(3, picks.size());
        BlockPos tree = new BlockPos(picks.get(0)[0], picks.get(0)[2] + 1, picks.get(0)[1]);
        chunk.setBlockState(tree, Blocks.SPRUCE_LOG.defaultBlockState(), false); // a trunk replaced the layer
        BlockPos ice = new BlockPos(picks.get(1)[0], picks.get(1)[2], picks.get(1)[1]);
        chunk.setBlockState(ice, Blocks.PACKED_ICE.defaultBlockState(), false); // an ice patch under the snow
        chunk.setBlockState(ice.above(), Blocks.SNOW.defaultBlockState(), false); // and the freeze feature's snow on it
        BlockPos plain = new BlockPos(picks.get(2)[0], picks.get(2)[2] + 1, picks.get(2)[1]);
        BlockState plainBefore = chunk.getBlockState(plain);
        chunk.setBlockState(plain, Blocks.SNOW.defaultBlockState(), false);

        NovigenSnowCleanup.restore(chunk, layers);
        assertSame(Blocks.SPRUCE_LOG, chunk.getBlockState(tree).getBlock(), "a tree keeps its place");
        assertEquals(Blocks.PACKED_ICE, chunk.getBlockState(ice).getBlock());
        assertEquals(1, layersOf(chunk.getBlockState(ice.above())), "snow on a changed ground block stays what the feature made it");
        assertSame(plainBefore, chunk.getBlockState(plain), "the plain column gets its layer back");
    }
}
