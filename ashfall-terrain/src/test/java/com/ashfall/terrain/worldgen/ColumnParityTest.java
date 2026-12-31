package com.ashfall.terrain.worldgen;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The far LODs (Noviux SeedGen) must show what the real chunks are, so this test generates real chunks with {@link TerraChunkGenerator} (fillFromNoise and
 * buildSurface on a ProtoChunk) and compares every block of every column with {@link TerraColumns#buildColumn}, which is what SeedGen calls. Many seeds,
 * chunks spread over the whole map (oceans, rivers, mountains, canyons, volcanoes), a biome registry with Terralith/BOP style and unknown modded biomes in it.
 */
class ColumnParityTest {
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
        TerraConfig.generateCaves = false;
        biomeRegistry = moddedBiomes();
        source = new TerraBiomeSource(biomeRegistry.asLookup(), true);
        generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);
    }

    /** vanilla's biomes plus stand-ins for Terralith and BOP (their ids, so the surface rules by id are exercised) and some unknown modded ones */
    static Registry<Biome> moddedBiomes() {
        return moddedBiomes(true);
    }

    static Registry<Biome> moddedBiomes(boolean extras) {
        HolderLookup.RegistryLookup<Biome> vanilla = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
        MappedRegistry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        vanilla.listElements().forEach(h -> registry.register(h.key(), h.value(), Lifecycle.stable()));
        String[] terralith = {"glacial_chasm", "ice_marsh", "frozen_cliffs", "wintry_forest", "wintry_lowlands", "siberian_grove", "siberian_taiga",
                "snowy_maple_forest", "snowy_shield", "snowy_cherry_grove", "birch_taiga", "alpine_grove", "alpine_highlands", "shield", "shield_clearing",
                "valley_clearing", "highlands", "forested_highlands", "temperate_highlands", "steppe", "emerald_peaks", "painted_mountains", "scarlet_mountains",
                "stony_spires", "windswept_spires", "haze_mountain", "granite_cliffs", "basalt_cliffs", "white_cliffs", "yosemite_cliffs", "amethyst_canyon",
                "rocky_mountains", "mountain_steppe", "gravel_beach", "blooming_valley", "blooming_plateau", "lavender_forest", "lavender_valley", "lush_valley",
                "sakura_grove", "sakura_valley", "moonlight_grove", "moonlight_valley", "yosemite_lowlands", "cloud_forest", "orchid_swamp", "amethyst_rainforest",
                "tropical_jungle", "rocky_jungle", "jungle_mountains", "ashen_savanna", "fractured_savanna", "savanna_slopes", "arid_highlands", "savanna_badlands",
                "ancient_sands", "gravel_desert", "desert_canyon", "desert_spires", "lush_desert", "red_oasis", "desert_oasis", "sandstone_valley", "bryce_canyon",
                "warped_mesa", "white_mesa", "yellowstone", "volcanic_peaks", "cave/andesite_caves", "cave/crystal_caves", "cave/thermal_caves"};
        for (int i = 0; extras && i < terralith.length; i++) {
            add(registry, "terralith", terralith[i], 0.05f + (i % 17) * 0.1f, 0.1f + (i % 9) * 0.1f);
        }
        String[] bop = {"volcano", "volcanic_plains", "dune_beach", "gravel_beach", "snowy_coniferous_forest", "snowy_fir_clearing", "snowy_maple_woods",
                "snowblossom_grove", "wintry_origin_valley", "auroral_garden", "coniferous_forest", "fir_clearing", "tundra", "cold_desert", "muskeg", "bog",
                "highland", "moor", "maple_woods", "redwood_forest", "crag", "jade_cliffs", "aspen_glade", "field", "forested_field", "grassland", "lavender_field",
                "mystic_grove", "old_growth_woodland", "orchard", "origin_valley", "pasture", "prairie", "pumpkin_patch", "seasonal_forest", "woodland",
                "ominous_woods", "dead_forest", "old_growth_dead_forest", "bayou", "marsh", "wetland", "floodplain", "rainforest", "rocky_rainforest", "tropics",
                "overgrown_greens", "fungal_jungle", "lush_savanna", "mediterranean_forest", "dryland", "shrubland", "scrubland", "rocky_shrubland", "lush_desert", "wasteland", "wasteland_steppe"};
        for (int i = 0; i < bop.length; i++) {
            add(registry, "biomesoplenty", bop[i], 0.1f + (i % 13) * 0.12f, 0.05f + (i % 7) * 0.15f);
        }
        String[] other = {"ember_peaks", "glacial_fen", "red_dunes", "blue_jungle", "ash_wasteland", "pine_ridge", "sunny_meadow", "salt_flats", "dark_bog",
                "frost_crag", "magma_caldera", "cloud_steppe", "obsidian_cliffs", "mossy_hollow", "coral_oasis", "old_forest", "birch_clearing"};
        for (int i = 0; extras && i < other.length; i++) {
            add(registry, "unknownmod", other[i], 0.0f + (i % 11) * 0.17f, 0.0f + (i % 5) * 0.22f);
        }
        // Terra's own coast biome (data/ashfall_terrain/worldgen/biome/rocky_ridges.json), so its surface rules are part of the comparison
        add(registry, "ashfall_terrain", "rocky_ridges", 0.3f, 0.6f);
        add(registry, "ashfall_terrain", "basalt_coast", 0.5f, 0.5f);
        add(registry, "ashfall_terrain", "sand_swept_savanna", 1.4f, 0.1f);
        add(registry, "ashfall_terrain", "highland_savanna", 2.0f, 0.0f);
        add(registry, "ashfall_terrain", "wisconsin_dells", 0.55f, 0.7f);
        add(registry, "ashfall_terrain", "hot_springs", 0.45f, 0.8f);
        // the polar seas and the Arctic
        add(registry, "ashfall_terrain", "breakaway_ocean", 0.0f, 0.5f);
        add(registry, "ashfall_terrain", "arctic_serene", -0.5f, 0.5f);
        add(registry, "ashfall_terrain", "the_arctic", -0.7f, 0.4f);
        add(registry, "ashfall_terrain", "arctic_tundra", 0.16f, 0.4f);
        // the Ruby Ranges (pre-emerald mountains), so their ruby veined rock is part of the parity comparisons
        add(registry, "ashfall_terrain", "ruby_ranges", 0.1f, 0.7f);
        // Terra's own cave biomes (data files in the mod)
        add(registry, "ashfall_terrain", "ice_caves", -0.7f, 0.4f);
        add(registry, "ashfall_terrain", "vibrant_caverns", 0.6f, 0.9f);
        add(registry, "ashfall_terrain", "sulfur_caves", 0.8f, 0.4f);
        add(registry, "ashfall_terrain", "sand_caves", 2.0f, 0.0f);
        add(registry, "ashfall_terrain", "volcanic_caves", 2.0f, 0.0f);
        // the Acidic Plain with the seas its rivers colour, and the Ribben caves
        add(registry, "ashfall_terrain", "acidic_plain", 0.85f, 0.5f);
        add(registry, "ashfall_terrain", "acidic_shallows_ocean", 0.6f, 0.5f);
        add(registry, "ashfall_terrain", "acidic_drift_ocean", 0.6f, 0.5f);
        add(registry, "ashfall_terrain", "ribben_caves", 0.9f, 0.4f);
        registry.freeze();
        return registry;
    }

    private static void add(MappedRegistry<Biome> registry, String ns, String path, float temperature, float downfall) {
        Biome biome = new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(temperature)
                .downfall(downfall)
                .specialEffects(new BiomeSpecialEffects.Builder().waterColor(4159204).waterFogColor(329011).fogColor(12638463).skyColor(7907327).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build();
        registry.register(ResourceKey.create(Registries.BIOME, new ResourceLocation(ns, path)), biome, Lifecycle.stable());
    }

    /** a structure manager that knows no structures: no foundations to raise the ground */
    static StructureManager noStructures() {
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
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
        generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
        generator.buildSurface(seed, chunk);
        // the cave entrances and mountain river tunnels/portals are part of what SeedGen shows
        if (com.ashfall.terrain.config.TerraConfig.generateCaves) carve(chunk, seed, true);
        generator.carveMountainRivers(chunk);
        return chunk;
    }

    @Test
    void columnsOfRealChunksEqualTheColumnsSeedGenBuilds() {
        long[] seeds = {1L, 42L, -7777L, 0xDEADBEEFCAFEL, 987654321987L, 31337L};
        int chunksPerSeed = 220;
        BlockState[] built = new BlockState[HEIGHT];
        long columns = 0;
        long badColumns = 0;
        long badBlocks = 0;
        TreeMap<String, Integer> kinds = new TreeMap<>();
        List<String> samples = new ArrayList<>();
        TreeMap<String, Integer> topBlocks = new TreeMap<>();

        for (long seed : seeds) {
            source.initForSeed(seed);
            Random pick = new Random(seed);
            for (int n = 0; n < chunksPerSeed; n++) {
                // spread over a 40 000 block square, with a share of chunks close to spawn
                int span = n < 40 ? 40 : 2500;
                int cx = pick.nextInt(span * 2) - span;
                int cz = pick.nextInt(span * 2) - span;
                ProtoChunk chunk = realChunk(seed, cx, cz);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int wx = (cx << 4) + lx;
                        int wz = (cz << 4) + lz;
                        TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                        columns++;
                        boolean bad = false;
                        BlockState top = null;
                        for (int i = 0; i < HEIGHT; i++) {
                            BlockState real = chunk.getBlockState(new net.minecraft.core.BlockPos(wx, MIN_Y + i, wz));
                            if (!real.isAir() && !real.is(net.minecraft.world.level.block.Blocks.WATER)) top = real;
                            if (real != built[i]) {
                                bad = true;
                                badBlocks++;
                                String kind = real.getBlock().getDescriptionId() + " vs " + built[i].getBlock().getDescriptionId();
                                kinds.merge(kind, 1, Integer::sum);
                                if (samples.size() < 12) {
                                    samples.add("seed " + seed + " x " + wx + " y " + (MIN_Y + i) + " z " + wz + ": real " + real + " seedgen " + built[i]);
                                }
                            }
                        }
                        if (top != null) topBlocks.merge(top.getBlock().getDescriptionId(), 1, Integer::sum);
                        if (bad) badColumns++;
                    }
                }
            }
        }
        System.out.println("PARITY columns " + columns + " mismatching columns " + badColumns + " mismatching blocks " + badBlocks);
        System.out.println("PARITY top blocks seen " + topBlocks);
        if (!kinds.isEmpty()) System.out.println("PARITY mismatch kinds " + kinds);
        samples.forEach(s -> System.out.println("PARITY sample " + s));
        assertEquals(0, badBlocks, "SeedGen columns differ from real chunk columns: " + badColumns + " of " + columns + " columns, " + kinds + " " + samples);
        assertTrue(topBlocks.size() > 6, "the sample should cover many surfaces, saw " + topBlocks);
    }

    /** The same comparison on an Acidic Plain, its coast and the sea around it, which the random places above hardly ever meet. */
    @Test
    void columnsOfTheAcidicPlainEqualTheColumnsSeedGenBuilds() {
        BlockState[] built = new BlockState[HEIGHT];
        long bad = 0, land = 0;
        String sample = "";
        for (long seed : new long[] {1L, 5807981371709050635L}) {
            source.initForSeed(seed);
            int[] at = source.nearestAcidicPlain(0, 0, 4);
            assertTrue(at != null, "no Acidic Plain for seed " + seed);
            for (int cx = (at[0] >> 4) - 36; cx <= (at[0] >> 4) + 36; cx += 6) {
                for (int cz = (at[1] >> 4) - 36; cz <= (at[1] >> 4) + 36; cz += 6) {
                    ProtoChunk chunk = realChunk(seed, cx, cz);
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int wx = (cx << 4) + lx, wz = (cz << 4) + lz;
                            if (TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null) >= SEA) land++;
                            for (int i = 0; i < HEIGHT; i++) {
                                BlockState real = chunk.getBlockState(new net.minecraft.core.BlockPos(wx, MIN_Y + i, wz));
                                if (real == built[i] || real.isAir() && built[i].isAir()) continue;
                                bad++;
                                sample = "x " + wx + " y " + (MIN_Y + i) + " z " + wz + ": real " + real + " seedgen " + built[i];
                            }
                        }
                    }
                }
            }
        }
        System.out.println("PARITY Acidic Plain: land columns " + land + ", mismatching blocks " + bad);
        assertEquals(0, bad, sample);
        assertTrue(land > 5000, "land columns " + land);
    }

    /** The cave step of a real chunk without structures: the rock that must stay closed (the snow fields of the Arctic) is put back after the carver. */
    private static void carve(ProtoChunk chunk, long seed, boolean entrancesOnly) {
        TerraChunkGenerator.StructureGround ground = generator.structureGround(chunk.getPos(), java.util.List.of());
        BlockState[][] roof = generator.snapshotStructureRoof(chunk, ground);
        generator.carveNoiseCaves(chunk, seed, entrancesOnly, ground);
        generator.restoreStructureRoof(chunk, ground, roof);
    }

    /** With caves on: the zone under the surface that SeedGen shows must hold the same caves as a real chunk carved over its whole height. */
    @Test
    void cavesOfRealChunksEqualTheCavesSeedGenBuilds() {
        boolean before = TerraConfig.generateCaves;
        TerraConfig.generateCaves = true;
        try {
            BlockState[] built = new BlockState[HEIGHT];
            long carved = 0;
            long bad = 0;
            for (long seed : new long[] {1L, 42L, -7777L}) {
                source.initForSeed(seed);
                Random pick = new Random(seed);
                for (int n = 0; n < 60; n++) {
                    int cx = pick.nextInt(5000) - 2500;
                    int cz = pick.nextInt(5000) - 2500;
                    ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
                    generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
                    generator.buildSurface(seed, chunk);
                    carve(chunk, seed, false);
                    generator.carveMountainRivers(chunk);
                    generator.clearFloatingLayers(chunk);
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int wx = (cx << 4) + lx;
                            int wz = (cz << 4) + lz;
                            int surface = TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                            for (int y = Math.max(MIN_Y, surface - TerraCaveField.ENTRANCE_DEPTH); y < MIN_Y + HEIGHT; y++) {
                                BlockState real = chunk.getBlockState(new net.minecraft.core.BlockPos(wx, y, wz));
                                if (built[y - MIN_Y].is(net.minecraft.world.level.block.Blocks.CAVE_AIR)) carved++;
                                // a chunk section holding nothing but air answers "air" for its cave air too, so air counts as air
                                // the ice of the ice caverns is laid by a later decoration step that SeedGen does not run at this depth, so ice in a real chunk is not a cave mismatch
                                boolean ice = real.is(net.minecraft.world.level.block.Blocks.PACKED_ICE) || real.is(net.minecraft.world.level.block.Blocks.BLUE_ICE);
                                if (!ice && real != built[y - MIN_Y] && !(real.isAir() && built[y - MIN_Y].isAir())) bad++;
                            }
                        }
                    }
                }
            }
            System.out.println("PARITY caves: carved blocks compared " + carved + ", mismatching blocks " + bad);
            assertEquals(0, bad, "SeedGen caves differ from the caves of real chunks");
            assertTrue(carved > 100, "the sample should hold cave blocks, saw " + carved);
        } finally {
            TerraConfig.generateCaves = before;
        }
    }

    /**
     * The massif of the Highland Savanna in the first screenshots Janne sent of it: the same caves in both, and no cave mouth in a wall (they stood in them as dark
     * holes with other stone around them).
     */
    @Test
    void theWallsOfTheHighlandSavannaAreWholeInBoth() {
        boolean before = TerraConfig.generateCaves;
        TerraConfig.generateCaves = true;
        try {
            long seed = 5807981371709050635L, bad = 0, walls = 0, holes = 0, carved = 0;
            source.initForSeed(seed);
            BlockState[] built = new BlockState[HEIGHT];
            net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
            for (int cx = 38; cx <= 58; cx += 2) {
                for (int cz = 194; cz <= 212; cz += 2) {
                    ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), biomeRegistry, null);
                    generator.fillFromNoise(Runnable::run, Blender.empty(), null, noStructures(), chunk).join();
                    generator.buildSurface(seed, chunk);
                    carve(chunk, seed, false);
                    generator.carveMountainRivers(chunk);
                    generator.clearFloatingLayers(chunk);
                    for (int wx = cx << 4; wx < (cx << 4) + 16; wx++) {
                        for (int wz = cz << 4; wz < (cz << 4) + 16; wz++) {
                            int surface = TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                            for (int y = surface - TerraCaveField.ENTRANCE_DEPTH; y < MIN_Y + HEIGHT; y++) {
                                BlockState real = chunk.getBlockState(p.set(wx, y, wz));
                                if (built[y - MIN_Y].is(net.minecraft.world.level.block.Blocks.CAVE_AIR)) carved++;
                                if (real != built[y - MIN_Y] && !(real.isAir() && built[y - MIN_Y].isAir())) bad++;
                            }
                            if (!TerraHighlands.is(source.getBiomeAtBlock(wx, wz))) continue;
                            int low = Math.min(Math.min(source.heightAt(wx - 1, wz, SEA), source.heightAt(wx + 1, wz, SEA)), Math.min(source.heightAt(wx, wz - 1, SEA), source.heightAt(wx, wz + 1, SEA)));
                            if (surface - low < 4) continue;
                            for (int y = low + 1; y < surface; y++) {
                                walls++;
                                if (chunk.getBlockState(p.set(wx, y, wz)).isAir()) holes++;
                            }
                        }
                    }
                }
            }
            System.out.println("PARITY Highland Savanna: carved blocks compared " + carved + ", mismatching blocks " + bad + ", wall blocks " + walls + ", holes in them " + holes);
            assertEquals(0, bad, "SeedGen caves differ from the caves of real chunks");
            assertTrue(walls > 1_000, "too few walls: " + walls);
            assertEquals(0, holes, "caves broke through the walls");
        } finally {
            TerraConfig.generateCaves = before;
        }
    }

    /**
     * The same real chunks against the ground SeedGen built before it called {@link TerraColumns} (its own copy of the rules, {@link LegacySeedGenGround}): not a
     * pass/fail check of today's code but the measurement of how far that copy was from the world, and a check that this test can see a difference at all.
     */
    @Test
    void theOldSeedGenCopyOfTheRulesWasFarFromTheRealChunks() {
        long[] seeds = {1L, 42L, -7777L, 0xDEADBEEFCAFEL, 987654321987L, 31337L};
        BlockState[] built = new BlockState[HEIGHT];
        long columns = 0;
        long badColumns = 0;
        long badTop = 0;
        TreeMap<String, Integer> topPairs = new TreeMap<>();
        for (long seed : seeds) {
            source.initForSeed(seed);
            Random pick = new Random(seed);
            for (int n = 0; n < 220; n++) {
                int span = n < 40 ? 40 : 2500;
                int cx = pick.nextInt(span * 2) - span;
                int cz = pick.nextInt(span * 2) - span;
                ProtoChunk chunk = realChunk(seed, cx, cz);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int wx = (cx << 4) + lx;
                        int wz = (cz << 4) + lz;
                        LegacySeedGenGround.build(source, wx, wz, MIN_Y, HEIGHT, SEA, built);
                        columns++;
                        boolean bad = false;
                        BlockState realTop = null;
                        BlockState oldTop = null;
                        for (int i = HEIGHT - 1; i >= 0; i--) {
                            BlockState real = chunk.getBlockState(new net.minecraft.core.BlockPos(wx, MIN_Y + i, wz));
                            if (real != built[i]) bad = true;
                            if (realTop == null && !real.isAir() && !real.is(net.minecraft.world.level.block.Blocks.WATER)) realTop = real;
                            if (oldTop == null && !built[i].isAir() && !built[i].is(net.minecraft.world.level.block.Blocks.WATER)) oldTop = built[i];
                        }
                        if (bad) badColumns++;
                        if (realTop != oldTop) {
                            badTop++;
                            topPairs.merge(realTop.getBlock().getDescriptionId() + " (real) -> " + oldTop.getBlock().getDescriptionId() + " (old SeedGen)", 1, Integer::sum);
                        }
                    }
                }
            }
        }
        System.out.println("PARITY OLD SEEDGEN columns " + columns + ", any block differs in " + badColumns + " (" + String.format("%.1f", 100.0 * badColumns / columns)
                + "%), the surface block differs in " + badTop + " (" + String.format("%.1f", 100.0 * badTop / columns) + "%)");
        topPairs.entrySet().stream().sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed()).limit(12)
                .forEach(e -> System.out.println("PARITY OLD SEEDGEN surface " + e.getValue() + "  " + e.getKey()));
        assertTrue(badColumns > 0, "the measurement should see the old copy differ from the real chunks");
    }
}

