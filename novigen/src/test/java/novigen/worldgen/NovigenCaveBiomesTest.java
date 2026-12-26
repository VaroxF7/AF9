package novigen.worldgen;

import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import novigen.util.OpenSimplexNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Novigen's ice, sand and volcanic caves: where the biomes go (under snowy land, under deserts and the Highland Savanna, deep down), that the lava tubes
 * never leave lava without a wall, and how the dressing pass dresses the faces of a cave (and that it does not depend on which chunk is first).
 */
class NovigenCaveBiomesTest {
    private static NovigenBiomeSource source;
    private static Method surfaceAt;
    private static final int MIN_Y = -96, SEA = 63;

    @BeforeAll
    static void bootstrap() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        surfaceAt = NovigenBiomeSource.class.getDeclaredMethod("surfaceAt", int.class, int.class);
        surfaceAt.setAccessible(true);
    }

    /** Other test classes in the same JVM switch the caves off (and leave them off): these tests need them on. */
    @BeforeEach
    void cavesOn() {
        novigen.config.NovigenConfig.generateCaves = true;
        novigen.config.NovigenConfig.generateCaveBiomes = true;
        novigen.config.NovigenConfig.volcanicCaveLava = true;
        novigen.config.NovigenConfig.generateIceCaverns = false; // the glacier caves and vibrant caverns have their own test (NovigenIceCavernsTest)
        novigen.config.NovigenConfig.generateVibrantCaverns = false;
        novigen.config.NovigenConfig.generateSulfurCaves = true; // the big sulfur caverns have their own test (NovigenSulfurCavernsTest)
        novigen.config.NovigenConfig.rockCavePools = true;
    }

    private static String id(Holder<Biome> h) {
        return h == null ? "-" : h.unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    @Test
    void climateCavesFollowTheLand() throws Exception {
        long snowMid = 0, iceUnderSnow = 0, sandMid = 0, sandUnderSand = 0, plainMid = 0, iceOrSandUnderPlain = 0, deep = 0, volcanicDeep = 0;
        long iceTooDeep = 0, sandTooDeep = 0, volcanicTooHigh = 0, topLayer = 0;
        for (long seed : new long[] {12345L, -42L, 777L}) {
            source.initForSeed(seed);
            for (int x = -24000; x < 24000; x += 613) {
                for (int z = -24000; z < 24000; z += 607) {
                    int cx = (x >> 2) << 2, cz = (z >> 2) << 2;
                    int surf = (int) surfaceAt.invoke(source, cx, cz);
                    int land = source.landKind(source.getBiomeAtBlock(cx, cz));
                    boolean volcanicLand = land == NovigenBiomeSource.LAND_VOLCANIC;
                    for (int y = -92; y <= 50; y += 4) {
                        String b = id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null));
                        boolean ice = b.equals("novigen:ice_caves"), sand = b.equals("novigen:sand_caves"), volcanic = b.equals("novigen:volcanic_caves");
                        if (y > surf - 16) {
                            if (ice || sand || volcanic) topLayer++;
                            continue;
                        }
                        if (ice && y < NovigenBiomeSource.ICE_CAVE_BOTTOM) iceTooDeep++;
                        if (sand && y < NovigenBiomeSource.SAND_CAVE_BOTTOM) sandTooDeep++;
                        if (volcanic && y >= (volcanicLand ? NovigenBiomeSource.VOLCANIC_TOP_VOLCANIC_LAND : NovigenBiomeSource.VOLCANIC_TOP)) volcanicTooHigh++;
                        if (y < -24) {
                            deep++;
                            if (volcanic) volcanicDeep++;
                        } else if (y >= NovigenBiomeSource.SAND_CAVE_FULL_Y || (y >= NovigenBiomeSource.ICE_CAVE_FULL_Y && land == NovigenBiomeSource.LAND_SNOWY)) {
                            if (land == NovigenBiomeSource.LAND_SNOWY) {
                                snowMid++;
                                if (ice) iceUnderSnow++;
                            } else if (land == NovigenBiomeSource.LAND_SANDY || land == NovigenBiomeSource.LAND_RED_SANDY) {
                                sandMid++;
                                if (sand) sandUnderSand++;
                            } else if (land == NovigenBiomeSource.LAND_PLAIN && source.climateAt(cx, cz)[0] > -0.1 && source.climateAt(cx, cz)[0] < 0.25
                                    && surf < NovigenColumns.snowLineAt(source, cx, cz, SEA) - 40) {
                                // temperate lowland: high mountains near the snow line get ice caves on purpose, so they are left out here
                                plainMid++;
                                if (ice || sand) iceOrSandUnderPlain++;
                            }
                        }
                    }
                }
            }
        }
        double pIce = 100.0 * iceUnderSnow / snowMid, pSand = 100.0 * sandUnderSand / sandMid, pPlain = 100.0 * iceOrSandUnderPlain / plainMid,
                pVolcanic = 100.0 * volcanicDeep / deep;
        System.out.printf("ice caves %.1f%% under snowy land (%d samples), sand caves %.1f%% under sandy land (%d), ice/sand under temperate lowland %.2f%%,"
                + " volcanic %.1f%% of the deep underground; misplaced: ice %d, sand %d, volcanic %d, top layer %d%n",
                pIce, snowMid, pSand, sandMid, pPlain, pVolcanic, iceTooDeep, sandTooDeep, volcanicTooHigh, topLayer);
        assertTrue(snowMid > 500 && sandMid > 200, "the sample must cover snowy and sandy land: " + snowMid + " " + sandMid);
        assertTrue(pIce > 35 && pIce < 80, "ice cave share under snowy land " + pIce);
        assertTrue(pSand > 35 && pSand < 80, "sand cave share under deserts and the Highland Savanna " + pSand);
        assertTrue(pPlain < 0.5, "ice or sand caves under temperate lowland " + pPlain);
        assertTrue(pVolcanic > 7 && pVolcanic < 25, "volcanic share of the deep underground " + pVolcanic);
        assertEquals(0, iceTooDeep + sandTooDeep + volcanicTooHigh + topLayer, "cave biomes outside their heights");
    }

    @Test
    void landKindsComeFromTheBiomeIds() {
        var registry = ColumnParityTest.moddedBiomes();
        java.util.function.Function<String, Integer> kind = name -> NovigenBiomeSource.classifyLand(
                registry.getHolderOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                        new net.minecraft.resources.ResourceLocation(name))));
        assertEquals(NovigenBiomeSource.LAND_SANDY, kind.apply("minecraft:desert"));
        assertEquals(NovigenBiomeSource.LAND_RED_SANDY, kind.apply("minecraft:badlands"));
        assertEquals(NovigenBiomeSource.LAND_RED_SANDY, kind.apply("novigen:highland_savanna"));
        assertEquals(NovigenBiomeSource.LAND_SNOWY, kind.apply("minecraft:snowy_plains"));
        assertEquals(NovigenBiomeSource.LAND_SNOWY, kind.apply("minecraft:jagged_peaks"));
        assertEquals(NovigenBiomeSource.LAND_SNOWY, kind.apply("minecraft:snowy_taiga"));
        assertEquals(NovigenBiomeSource.LAND_PLAIN, kind.apply("minecraft:plains"));
        assertEquals(NovigenBiomeSource.LAND_PLAIN, kind.apply("minecraft:savanna"));
        assertEquals(NovigenBiomeSource.LAND_PLAIN, kind.apply("minecraft:beach"));
        assertEquals(NovigenBiomeSource.LAND_VOLCANIC, kind.apply("biomesoplenty:volcanic_plains"));
        assertEquals(NovigenBiomeSource.LAND_SANDY, kind.apply("biomesoplenty:lush_desert"));
        assertEquals(NovigenBiomeSource.LAND_PLAIN, kind.apply("biomesoplenty:dune_beach"));
    }

    /**
     * The three biome files must load, and their features must keep the order the vanilla biomes use: the chunk generator sorts the features
     * of every biome of the source once, and a step listed in another order (two ores swapped, say) stops the world from loading with
     * "Feature order cycle found".
     */
    @Test
    void caveBiomeFilesLoadAndKeepVanillaFeatureOrder() throws Exception {
        HolderLookup.Provider vanilla = VanillaRegistries.createLookup();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, vanilla);
        List<Holder<Biome>> all = new ArrayList<>(vanilla.lookupOrThrow(Registries.BIOME).listElements().toList());
        for (String name : new String[] {"dripstone_caves", "lush_caves", "plains"}) {
            Holder<Biome> b = all.stream().filter(h -> id(h).equals("minecraft:" + name)).findFirst().orElseThrow();
            List<HolderSet<PlacedFeature>> steps = b.value().getGenerationSettings().features();
            for (int i = 0; i < steps.size(); i++) {
                System.out.println("vanilla " + name + " step " + i + ": "
                        + steps.get(i).stream().map(f -> f.unwrapKey().map(k -> k.location().toString()).orElse("?")).toList());
            }
        }
        for (String name : new String[] {"ice_caves", "sand_caves", "volcanic_caves", "vibrant_caverns", "sulfur_caves"}) {
            String path = "/data/novigen/worldgen/biome/" + name + ".json";
            try (Reader reader = new InputStreamReader(NovigenCaveBiomesTest.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
                JsonElement json = JsonParser.parseReader(reader);
                Biome biome = Biome.DIRECT_CODEC.parse(ops, json).getOrThrow(false, message -> {});
                all.add(Holder.direct(biome));
            }
        }
        // throws "Feature order cycle found" when a file lists shared features in another order than the vanilla biomes
        FeatureSorter.buildFeaturesPerStep(all, b -> b.value().getGenerationSettings().features(), true);
    }

    // ------------------------------------------------------------------ lava tubes

    @Test
    void lavaTubesHoldTheirLava() {
        int seeds = 0, lava = 0, air = 0, crust = 0, spilled = 0, sealChecks = 0;
        for (long seed : new long[] {12345L, -42L, 777L, 9001L}) {
            source.initForSeed(seed);
            int[] found = findTube();
            if (found == null) continue;
            seeds++;
            int r = 28;
            Map<Long, NovigenColumns.ArrayColumn> world = new HashMap<>();
            Map<Long, BlockState[]> arrays = new HashMap<>();
            NovigenCaveField field = source.caveField();
            int maxY = MIN_Y + 607;
            for (int x = found[0] - r; x <= found[0] + r; x++) {
                for (int z = found[1] - r; z <= found[1] + r; z++) {
                    int groundY = NovigenColumns.clampSurface(NovigenColumns.rawHeight(source, x, z, SEA), MIN_Y, maxY);
                    BlockState[] states = new BlockState[groundY - MIN_Y + 1];
                    for (int i = 0; i < states.length; i++) states[i] = i < 5 ? Blocks.BEDROCK.defaultBlockState() : Blocks.STONE.defaultBlockState();
                    NovigenColumns.ArrayColumn col = new NovigenColumns.ArrayColumn(states, MIN_Y);
                    NovigenColumns.carveCaves(col, field, x, z, groundY, MIN_Y, SEA, seed, MIN_Y);
                    world.put(BlockPos.asLong(x, 0, z), col);
                    arrays.put(BlockPos.asLong(x, 0, z), states);
                }
            }
            NovigenLavaTubes.Cache cache = new NovigenLavaTubes.Cache();
            for (int x = found[0] - r; x <= found[0] + r; x++) {
                for (int z = found[1] - r; z <= found[1] + r; z++) {
                    NovigenLavaTubes.carve(world.get(BlockPos.asLong(x, 0, z)), null, source, field, cache, x, z, MIN_Y, maxY, SEA);
                }
            }
            for (int x = found[0] - r + 1; x < found[0] + r; x++) {
                for (int z = found[1] - r + 1; z < found[1] + r; z++) {
                    NovigenColumns.ArrayColumn col = world.get(BlockPos.asLong(x, 0, z));
                    for (int y = -70; y <= -10; y++) {
                        BlockState s = col.get(y);
                        if (s.is(Blocks.MAGMA_BLOCK)) crust++;
                        if (s.is(Blocks.CAVE_AIR)) air++;
                        if (!s.is(Blocks.LAVA)) continue;
                        lava++;
                        boolean held = holds(col.get(y - 1));
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            held &= holds(world.get(BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ())).get(y));
                        }
                        if (!held) spilled++;
                    }
                }
            }
            if (sealOpenLavaCrustsWhatACarverOpened(world, found, maxY)) sealChecks++;
        }
        System.out.printf("lava tubes: %d seeds with a tube, lava %d, crust %d, cave air %d, spilled %d, seal checks %d%n", seeds, lava, crust, air,
                spilled, sealChecks);
        assertTrue(seeds >= 2, "tubes should be found for most seeds");
        assertTrue(lava > 30, "the tubes should carry lava rivers: " + lava);
        assertEquals(0, spilled, "lava next to open air or over it");
        assertTrue(sealChecks >= 1, "the decoration-time seal should be checked on at least one tube");
    }

    /**
     * The decoration-time seal: on a carved tube it finds nothing to do; after a tunnel (as a neighbouring chunk's vanilla carver would cut) opens
     * the rock beside a lava block, that block and only lava touching the opening becomes crust, and no lava is left open. False when the chunk of
     * the tube has no lava block with a rock side to open.
     */
    private static boolean sealOpenLavaCrustsWhatACarverOpened(Map<Long, NovigenColumns.ArrayColumn> world, int[] found, int maxY) {
        WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState", "m_8055_" -> {
                        BlockPos p = (BlockPos) args[0];
                        yield world.get(BlockPos.asLong(p.getX(), 0, p.getZ())).get(p.getY());
                    }
                    case "setBlock", "m_7731_" -> {
                        BlockPos p = (BlockPos) args[0];
                        world.get(BlockPos.asLong(p.getX(), 0, p.getZ())).set(p.getY(), (BlockState) args[1]);
                        yield true;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        net.minecraft.world.level.ChunkPos chunk = new net.minecraft.world.level.ChunkPos(found[0] >> 4, found[1] >> 4);
        assertEquals(0, NovigenLavaTubes.sealOpenLava(level, chunk, source, MIN_Y, maxY, SEA), "a freshly carved tube has no open lava");
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                NovigenColumns.ArrayColumn col = world.get(BlockPos.asLong(x, 0, z));
                for (int y = -70; y <= -10; y++) {
                    if (!col.get(y).is(Blocks.LAVA)) continue;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        NovigenColumns.ArrayColumn next = world.get(BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ()));
                        BlockState rock = next.get(y);
                        if (rock.is(Blocks.LAVA) || rock.isAir()) continue;
                        next.set(y, Blocks.CAVE_AIR.defaultBlockState()); // the carver's tunnel
                        int sealed = NovigenLavaTubes.sealOpenLava(level, chunk, source, MIN_Y, maxY, SEA);
                        assertTrue(col.get(y).is(Blocks.MAGMA_BLOCK), "the opened lava block becomes crust");
                        assertTrue(sealed >= 1 && sealed <= 5, "only lava touching the opening is crusted: " + sealed);
                        for (int ax = chunk.getMinBlockX(); ax <= chunk.getMaxBlockX(); ax++) {
                            for (int az = chunk.getMinBlockZ(); az <= chunk.getMaxBlockZ(); az++) {
                                NovigenColumns.ArrayColumn c = world.get(BlockPos.asLong(ax, 0, az));
                                for (int ay = -70; ay <= -10; ay++) {
                                    if (!c.get(ay).is(Blocks.LAVA)) continue;
                                    boolean held = holds(c.get(ay - 1));
                                    for (Direction e : Direction.Plane.HORIZONTAL) {
                                        held &= holds(world.get(BlockPos.asLong(ax + e.getStepX(), 0, az + e.getStepZ())).get(ay));
                                    }
                                    assertTrue(held, "lava left open after the seal at " + ax + " " + ay + " " + az);
                                }
                            }
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean holds(BlockState s) {
        return s.is(Blocks.LAVA) || (!s.isAir() && s.getFluidState().isEmpty());
    }

    /** A column on the centre line of a tube, or null. */
    private static int[] findTube() {
        for (int x = -30000; x < 30000; x += 53) {
            for (int z = -30000; z < 30000; z += 1009) {
                int groundY = NovigenColumns.clampSurface(NovigenColumns.rawHeight(source, x, z, SEA), MIN_Y, MIN_Y + 607);
                NovigenLavaTubes.Section s = NovigenLavaTubes.sectionAt(source, x, z, groundY, MIN_Y);
                if (s != null && s.halfWidth > 4.0f && s.dist < 1.5f) return new int[] {x, z};
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the dressing pass on a small world

    /** A world of stone from y=-64 to 40 (air above), held in a map; a cave is carved into it as cave air. */
    private static final class MapWorld {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final WorldGenLevel level;

        MapWorld() {
            this.level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getBlockState", "m_8055_" -> get((BlockPos) args[0]);
                        case "setBlock", "m_7731_" -> {
                            this.blocks.put(((BlockPos) args[0]).asLong(), (BlockState) args[1]);
                            yield true;
                        }
                        case "getMinBuildHeight", "m_141937_" -> -64;
                        case "getMaxBuildHeight", "m_151558_" -> 320;
                        case "hashCode" -> System.identityHashCode(proxy);
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }

        BlockState get(BlockPos pos) {
            BlockState s = this.blocks.get(pos.asLong());
            if (s != null) return s;
            return pos.getY() <= 40 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        BlockState get(int x, int y, int z) {
            return get(new BlockPos(x, y, z));
        }

        /** a room with steps in the floor in chunk (0, 0) and a tunnel that runs through chunk (1, 0) */
        void carveCave() {
            for (int x = 2; x <= 13; x++) {
                for (int z = 2; z <= 13; z++) {
                    int floor = x < 6 ? 0 : (x < 10 ? 1 : 2);
                    for (int y = floor; y <= 6; y++) this.blocks.put(BlockPos.asLong(x, y, z), Blocks.CAVE_AIR.defaultBlockState());
                }
            }
            for (int x = 10; x <= 28; x++) {
                for (int z = 6; z <= 8; z++) {
                    for (int y = 2; y <= 4; y++) this.blocks.put(BlockPos.asLong(x, y, z), Blocks.CAVE_AIR.defaultBlockState());
                }
            }
        }
    }

    private static NovigenCaveBiomes.Pass pass(MapWorld world, int chunkX, int kind) {
        if (kind == NovigenCaveBiomes.ROCK || kind == NovigenCaveBiomes.VIBRANT) return rockPass(world, chunkX, kind, 99L);
        return new NovigenCaveBiomes.Pass(world.level, chunkX << 4, 0, (x, y, z) -> kind, new OpenSimplexNoise(99L), 99L, null, RandomSource.create(5L));
    }

    /** Dark rock with bodies of ice in it: here seen by the stand-ins the unregistered Novigen blocks have in {@link NovigenIceCaverns#block}. */
    @Test
    void iceCavesGetRockIceAndRime() {
        Map<String, Integer> floors = new java.util.TreeMap<>(), walls = new java.util.TreeMap<>();
        for (long seed = 0; seed < 12; seed++) {
            MapWorld world = new MapWorld();
            world.carveCave();
            new NovigenCaveBiomes.Pass(world.level, 0, 0, (x, y, z) -> NovigenCaveBiomes.ICE, new OpenSimplexNoise(seed), seed, null, RandomSource.create(seed)).run();
            for (int x = 2; x <= 13; x++) {
                for (int z = 2; z <= 13; z++) {
                    int floor = x < 6 ? 0 : (x < 10 ? 1 : 2);
                    floors.merge(world.get(x, floor - 1, z).getBlock().getDescriptionId(), 1, Integer::sum);
                }
            }
            for (int y = 2; y <= 6; y++) {
                for (int z = 2; z <= 13; z++) walls.merge(world.get(1, y, z).getBlock().getDescriptionId(), 1, Integer::sum);
            }
            assertTrue(world.get(20, 1, 7).is(Blocks.STONE), "the next chunk's blocks are left to that chunk");
        }
        System.out.println("ice cave floors " + floors + ", walls " + walls);
        assertTrue(!floors.containsKey("block.minecraft.stone") && !walls.containsKey("block.minecraft.stone"), "every face is dressed");
        for (String floor : new String[] {"snow_block", "ice", "gravel", "deepslate"}) {
            assertTrue(floors.getOrDefault("block.minecraft." + floor, 0) > 30, "floors of " + floor + ": " + floors);
        }
        int rock = walls.getOrDefault("block.minecraft.deepslate", 0) + walls.getOrDefault("block.minecraft.tuff", 0);
        int ice = walls.getOrDefault("block.minecraft.packed_ice", 0) + walls.getOrDefault("block.minecraft.blue_ice", 0);
        assertTrue(rock > ice && ice * 6 > rock, "more dark rock than ice, but both: " + walls);
    }

    @Test
    void sandNeverHangsOverAir() {
        for (int kind : new int[] {NovigenCaveBiomes.SAND, NovigenCaveBiomes.RED_SAND}) {
            MapWorld world = new MapWorld();
            world.carveCave();
            // a thin floor: the room's floor at x 2..5 lies over a second cave one block lower
            for (int x = 2; x <= 5; x++) {
                for (int z = 2; z <= 13; z++) world.blocks.put(BlockPos.asLong(x, -2, z), Blocks.CAVE_AIR.defaultBlockState());
            }
            pass(world, 0, kind).run();
            int sand = 0;
            for (Map.Entry<Long, BlockState> e : world.blocks.entrySet()) {
                BlockState s = e.getValue();
                if (!s.is(Blocks.SAND) && !s.is(Blocks.RED_SAND)) continue;
                sand++;
                BlockState below = world.get(BlockPos.of(e.getKey()).below());
                assertTrue(!below.isAir() && below.getFluidState().isEmpty(), "sand over " + below + " at " + BlockPos.of(e.getKey()));
            }
            assertTrue(sand > 20, "sand drifts on the floors: " + sand);
            assertTrue(NovigenCaveBiomes.isSandstone(world.get(1, 4, 7)) || world.get(1, 4, 7).isAir(), "sandstone walls, got " + world.get(1, 4, 7));
        }
    }

    /** The pass over the ordinary caves under rainy land whose ground lies at y=70. */
    private static NovigenCaveBiomes.Pass rockPass(MapWorld world, int chunkX, int kind, long seed) {
        OpenSimplexNoise noise = new OpenSimplexNoise(seed);
        return new NovigenCaveBiomes.Pass(world.level, chunkX << 4, 0, (x, y, z) -> kind, noise, seed, null, RandomSource.create(seed),
                new NovigenRockCaves(noise, chunkX << 4, 0, (x, z) -> 70f, (x, z) -> 1f));
    }

    /** Rock is most of the picture, with moss, gravel, rubble and flowstone (its stand-in, sandstone) in it; gravel lies on something and water is held. */
    @Test
    void ordinaryCavesKeepTheirRock() {
        Map<String, Integer> floors = new java.util.TreeMap<>(), walls = new java.util.TreeMap<>();
        int water = 0;
        for (long seed = 0; seed < 40; seed++) {
            MapWorld world = new MapWorld();
            world.carveCave();
            for (int x = 2; x <= 5; x++) { // a second cave under a thin floor
                for (int z = 2; z <= 13; z++) world.blocks.put(BlockPos.asLong(x, -2, z), Blocks.CAVE_AIR.defaultBlockState());
            }
            rockPass(world, 0, NovigenCaveBiomes.ROCK, seed).run();
            for (int x = 2; x <= 13; x++) {
                for (int z = 2; z <= 13; z++) floors.merge(world.get(x, (x < 6 ? 0 : x < 10 ? 1 : 2) - 1, z).getBlock().getDescriptionId(), 1, Integer::sum);
            }
            for (int y = 2; y <= 6; y++) {
                for (int z = 2; z <= 13; z++) walls.merge(world.get(1, y, z).getBlock().getDescriptionId(), 1, Integer::sum);
            }
            for (Map.Entry<Long, BlockState> e : world.blocks.entrySet()) {
                BlockPos p = BlockPos.of(e.getKey());
                if (NovigenRockCaves.falls(e.getValue())) assertTrue(NovigenRockCaves.carries(world.get(p.below())), "gravel over " + world.get(p.below()) + " at " + p);
                if (!e.getValue().is(Blocks.WATER)) continue;
                water++;
                for (Direction d : Direction.values()) {
                    BlockState s = world.get(p.relative(d));
                    if (d != Direction.UP) assertTrue(s.is(Blocks.WATER) || !s.isAir() && s.getFluidState().isEmpty(), "water beside " + s + " at " + p);
                }
            }
            assertTrue(world.get(20, 1, 7).is(Blocks.STONE), "the next chunk's blocks are left to that chunk");
        }
        System.out.println("ordinary cave floors " + floors + ", walls " + walls + ", water " + water);
        int wall = walls.values().stream().mapToInt(Integer::intValue).sum(), floor = floors.values().stream().mapToInt(Integer::intValue).sum();
        // stone and the deepslate that comes up into it in places are both natural rock
        int bareWall = walls.getOrDefault("block.minecraft.stone", 0) + walls.getOrDefault("block.minecraft.deepslate", 0);
        int bareFloor = floors.getOrDefault("block.minecraft.stone", 0) + floors.getOrDefault("block.minecraft.deepslate", 0);
        assertTrue(bareWall * 100 > wall * 45, "walls are mostly natural rock: " + walls);
        assertTrue(bareFloor * 100 > floor * 12, "bare rock between the patches of the floor: " + floors);
        assertTrue(floors.getOrDefault("block.minecraft.gravel", 0) * 100 > floor * 8, "gravel floors: " + floors);
        int moss = floors.getOrDefault("block.minecraft.moss_block", 0);
        assertTrue(moss > 0 && moss * 100 < floor * 12, "moss is the exception: " + floors);
        assertTrue(walls.getOrDefault("block.minecraft.sandstone", 0) * 100 > wall * 8, "flowstone in limestone: " + walls);
        assertTrue(water > 20, "pools: " + water);
    }

    /** Under the wettest land only a few ordinary caves are green, but every vibrant cavern is (Janne 2026-12-24: "not all caves should be covered in moss"). */
    @Test
    void mostOrdinaryCavesHaveNoMoss() {
        int places = 0, green = 0, vibrantCaverns = 0;
        for (long seed = 1; seed <= 6; seed++) {
            OpenSimplexNoise noise = new OpenSimplexNoise(seed);
            for (int x = 0; x < 3200; x += 64) {
                for (int z = 0; z < 3200; z += 64) {
                    NovigenRockCaves rock = new NovigenRockCaves(noise, x, z, (a, b) -> 100f, (a, b) -> 1f);
                    int wet = 0, wetVibrant = 0;
                    for (int dx = 0; dx < 16; dx += 4) {
                        for (int dz = 0; dz < 16; dz += 4) {
                            if (rock.life(x + dx, 30, z + dz, false) > NovigenRockCaves.WET) wet++;
                            if (rock.life(x + dx, 30, z + dz, true) > NovigenRockCaves.WET) wetVibrant++;
                        }
                    }
                    places++;
                    if (wet > 2) green++;
                    if (wetVibrant > 2) vibrantCaverns++;
                }
            }
        }
        System.out.printf("mossy places under wet land: ordinary caves %.1f %%, vibrant caverns %.1f %%%n", 100.0 * green / places, 100.0 * vibrantCaverns / places);
        assertTrue(green * 100 > places * 10 && green * 100 < places * 25, "green ordinary caves: " + green + " of " + places);
        assertTrue(vibrantCaverns * 100 > places * 60, "green vibrant caverns: " + vibrantCaverns + " of " + places);
    }

    /** Near the ground, which the far terrain shows through cave mouths, the rock stays bare. */
    @Test
    void cavesNearTheGroundStayBare() {
        OpenSimplexNoise noise = new OpenSimplexNoise(3L);
        NovigenRockCaves rock = new NovigenRockCaves(noise, 0, 0, (x, z) -> 40f + x, (x, z) -> 1f);
        for (int x = -10; x < 26; x++) {
            for (int z = -10; z < 26; z++) {
                assertTrue(rock.limit(x, z) <= 40 + x - 16 && rock.limit(x, z) >= 40 + x - 28, "limit " + rock.limit(x, z) + " under ground at " + (40 + x));
                assertTrue(rock.limit(x, z) <= rock.highest());
            }
        }
    }

    @Test
    void volcanicLavaPoolsAreHeld() {
        int lava = 0;
        for (long salt = 0; salt < 6; salt++) {
            MapWorld world = new MapWorld();
            world.carveCave();
            new NovigenCaveBiomes.Pass(world.level, 0, 0, (x, y, z) -> NovigenCaveBiomes.VOLCANIC, new OpenSimplexNoise(salt), salt, null,
                    RandomSource.create(salt)).run();
            for (Map.Entry<Long, BlockState> e : world.blocks.entrySet()) {
                if (!e.getValue().is(Blocks.LAVA)) continue;
                lava++;
                BlockPos p = BlockPos.of(e.getKey());
                assertTrue(holds(world.get(p.below())), "lava over " + world.get(p.below()));
                for (Direction d : Direction.Plane.HORIZONTAL) assertTrue(holds(world.get(p.relative(d))), "lava beside " + world.get(p.relative(d)));
            }
        }
        System.out.printf("volcanic cave: %d lava pool blocks over 6 worlds%n", lava);
    }

    @Test
    void dressingDoesNotDependOnWhichChunkComesFirst() {
        for (int kind : new int[] {NovigenCaveBiomes.ICE, NovigenCaveBiomes.SAND, NovigenCaveBiomes.VOLCANIC, NovigenCaveBiomes.ROCK, NovigenCaveBiomes.VIBRANT}) {
            MapWorld ab = new MapWorld();
            ab.carveCave();
            pass(ab, 0, kind).dress();
            pass(ab, 1, kind).dress();
            MapWorld ba = new MapWorld();
            ba.carveCave();
            pass(ba, 1, kind).dress();
            pass(ba, 0, kind).dress();
            assertEquals(ab.blocks, ba.blocks, "the dressing of kind " + kind + " depends on the chunk order");
            assertTrue(!ab.get(16, 3, 5).is(Blocks.STONE), "the tunnel wall in the second chunk is dressed");
        }
    }
}
