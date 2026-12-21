package me.cortex.voxy.seedgen.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Dumps SeedGen's columns for an area in the same text format as the dump of a real headless world (tools: /tmp/dumpreal.py), to compare what real chunks hold and SeedGen
 * builds, column by column. Off unless MATCH_OUT is set (environment): MATCH_SEED, MATCH_X0, MATCH_Z0, MATCH_W, MATCH_H, MATCH_DECORATE=1 (the real surface decoration), MATCH_EXTRA (data jars of other mods, ':' separated).
 */
class RealMatchDumpTest {
    private static long SEED = 5807981371709050635L;
    private static NovigenSeedTerrain terrain;
    private static RegistryAccess.Frozen registries;

    @BeforeAll
    static void load() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getenv("MATCH_OUT") != null, "MATCH_OUT not set");
        if (System.getenv("MATCH_SEED") != null) SEED = Long.parseLong(System.getenv("MATCH_SEED"));
        SharedConstants.tryDetectVersion();
        try { // Forge 47.4: Bootstrap starts the network handshake, whose events need listener lists the event transformer would have made
            Class<?> networkEvent = Class.forName("net.minecraftforge.network.NetworkEvent");
            java.lang.reflect.Field f = net.minecraftforge.eventbus.api.EventListenerHelper.class.getDeclaredField("listeners");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            net.minecraftforge.eventbus.internal.Cache<Class<?>, net.minecraftforge.eventbus.ListenerList> cache = (net.minecraftforge.eventbus.internal.Cache<Class<?>, net.minecraftforge.eventbus.ListenerList>) f.get(null);
            cache.computeIfAbsent(networkEvent, c -> new net.minecraftforge.eventbus.ListenerList());
            for (Class<?> nested : networkEvent.getDeclaredClasses()) {
                if (net.minecraftforge.eventbus.api.Event.class.isAssignableFrom(nested)) cache.computeIfAbsent(nested, c -> new net.minecraftforge.eventbus.ListenerList());
            }
        } catch (Throwable ignored) {
        }
        Bootstrap.bootStrap();
        NovigenTestBlocks.register();
        PackRepository packs = new PackRepository(new ServerPacksSource());
        packs.reload();
        packs.setSelected(packs.getAvailableIds());
        List<PackResources> opened = new ArrayList<>(packs.openAllSelected());
        // the data of the novigen mod, from the jar (or class folders) on the class path, as the game reads a mod's data
        Path jar = Paths.get(novigen.worldgen.NovigenBiomeSource.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path root = Files.isDirectory(jar) ? jar : FileSystems.newFileSystem(jar).getPath("/");
        opened.add(new PathPackResources("novigen", root, false));
        String extra = System.getenv("MATCH_EXTRA");
        if (extra != null && !extra.isEmpty()) {
            for (String jarPath : extra.split(":")) {
                Path other = Paths.get(jarPath);
                opened.add(new PathPackResources(other.getFileName().toString(), FileSystems.newFileSystem(other).getPath("/"), false));
            }
        }
        CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, opened);
        RegistryAccess.Frozen builtIn = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        registries = RegistryDataLoader.load(resources, builtIn, RegistryDataLoader.WORLDGEN_REGISTRIES.stream().filter(d -> !d.key().location().getPath().equals("worldgen/world_preset")).toList());
        registries.registries().forEach(e -> bindTags(e, resources));
        // the tags of the game's own registries (blocks, fluids): `state.is(BlockTags.DIRT)` and every survival check of a plant read them, and a unit test has no tag reload
        for (Registry<?> own : List.of(BuiltInRegistries.BLOCK, BuiltInRegistries.FLUID)) {
            try {
                bindTags(own, resources);
            } catch (RuntimeException e) {
                System.out.println("MATCH could not bind the tags of " + own.key() + ": " + e);
            }
        }
        applyBiomeModifiers(registries, resources);
        ClientWorldgen.useForTests(registries, resources);
        Holder<NoiseGeneratorSettings> noise = registries.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        me.cortex.voxy.seedgen.gpu.GroundAhead.force(false);
        // the one-time "built on the CPU" log line reads the game's config folder, which a unit test has not got
        java.lang.reflect.Field announced = NovigenSeedTerrain.class.getDeclaredField("CPU_ANNOUNCED");
        announced.setAccessible(true);
        ((java.util.concurrent.atomic.AtomicBoolean) announced.get(null)).set(true);
        terrain = NovigenSeedTerrain.create(SEED, true, registries, registries, noise, -96, 608, 63, null);
    }

    /**
     * The biome modifiers of the data (data/&lt;mod&gt;/forge/biome_modifier), as a server applies them at start: they add and remove features, which shifts the
     * index (and so the random seed) of every feature after them. A unit test has no Forge registry events, so the serializers it needs are listed here.
     */
    private static void applyBiomeModifiers(RegistryAccess access, ResourceManager resources) {
        Map<String, com.mojang.serialization.Codec<? extends net.minecraftforge.common.world.BiomeModifier>> codecs = Map.of(
                "forge:add_features", net.minecraftforge.common.ForgeMod.ADD_FEATURES_BIOME_MODIFIER_TYPE.get(),
                "forge:remove_features", net.minecraftforge.common.ForgeMod.REMOVE_FEATURES_BIOME_MODIFIER_TYPE.get(),
                "novigen:remove_optional_features", novigen.worldgen.RemoveOptionalFeaturesBiomeModifier.CODEC);
        List<net.minecraftforge.common.world.BiomeModifier> modifiers = new ArrayList<>();
        net.minecraft.resources.RegistryOps<com.google.gson.JsonElement> ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, access);
        for (Map.Entry<ResourceLocation, net.minecraft.server.packs.resources.Resource> e : new java.util.TreeMap<>(resources.listResources("forge/biome_modifier", id -> id.getPath().endsWith(".json"))).entrySet()) {
            try (java.io.Reader reader = e.getValue().openAsReader()) {
                com.google.gson.JsonObject json = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                com.mojang.serialization.Codec<? extends net.minecraftforge.common.world.BiomeModifier> codec = codecs.get(json.get("type").getAsString());
                if (codec == null) continue; // spawns, ores of other mods: no effect on the surface features
                modifiers.add(codec.parse(ops, json).getOrThrow(false, msg -> { throw new IllegalStateException(e.getKey() + ": " + msg); }));
            } catch (Exception ex) {
                System.out.println("MATCH could not read the biome modifier " + e.getKey() + ": " + ex);
            }
        }
        ClientWorldgen.applyBiomeModifiers(access, modifiers);
    }

    private static <T> void bindTags(RegistryAccess.RegistryEntry<T> entry, ResourceManager resources) {
        bindTags(entry.value(), resources);
    }

    private static <T> void bindTags(Registry<T> registry, ResourceManager resources) {
        ResourceKey<? extends Registry<T>> key = registry.key();
        @SuppressWarnings({"unchecked", "rawtypes"})
        TagLoader<Holder<T>> loader = new TagLoader((id) -> registry.getHolder(ResourceKey.create(key, (ResourceLocation) id)), TagManager.getTagDir(key));
        Map<TagKey<T>, List<Holder<T>>> bound = new HashMap<>();
        loader.loadAndBuild(resources).forEach((id, holders) -> bound.put(TagKey.create(key, id), List.copyOf(holders)));
        registry.bindTags(bound);
    }

    private static final class Dump implements SeedTerrain.ColumnSink {
        final java.io.Writer out;
        final int x0, z0, x1, z1;

        Dump(java.io.Writer out, int x0, int z0, int x1, int z1) {
            this.out = out;
            this.x0 = x0;
            this.z0 = z0;
            this.x1 = x1;
            this.z1 = z1;
        }

        public boolean wantsChunk(int x, int z) {
            return true;
        }

        public void column(int wx, int wz, int stride, ColumnSpans spans) {
            if (wx < x0 || wx > x1 || wz < z0 || wz > z1) return;
            StringBuilder names = new StringBuilder();
            int top = Integer.MIN_VALUE;
            int count = 0;
            for (int i = spans.count() - 1; i >= 0 && count < 8; i--) {
                BlockState state = spans.state(i);
                if (state.isAir()) continue;
                if (top == Integer.MIN_VALUE) top = spans.top(i) - 1;
                int blocks = spans.top(i) - spans.bottom(i);
                for (int k = 0; k < blocks && count < 8; k++, count++) {
                    if (count > 0) names.append(';');
                    names.append(NovigenTestBlocks.name(state.getBlock()));
                    if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS)) {
                        names.append('[').append(state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS)).append(']');
                    }
                }
            }
            try {
                synchronized (out) {
                    out.write(wx + " " + wz + " " + (top + (int) offsetY) + " " + names + "\n");
                }
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        }

        public void chunkFinished(int x, int z) {
        }
    }

    private static final long offsetY = -96;

    @Test
    void debugColumn() throws Exception {
        String at = System.getenv("MATCH_DEBUG");
        org.junit.jupiter.api.Assumptions.assumeTrue(at != null, "MATCH_DEBUG not set");
        String[] p = at.split(",");
        int wx = Integer.parseInt(p[0]), wz = Integer.parseInt(p[1]);
        net.minecraft.world.level.block.state.BlockState[] states = new net.minecraft.world.level.block.state.BlockState[704];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        int[] slope = new int[1];
        java.lang.reflect.Field bf = NovigenSeedTerrain.class.getDeclaredField("biomes"); bf.setAccessible(true); var src = (novigen.worldgen.NovigenBiomeSource) bf.get(terrain);
        int surface = novigen.worldgen.NovigenColumns.buildColumn(src, src.getBiomeAtBlock(wx, wz), wx, wz, -96, 608, 63, states, slope, null);
        StringBuilder sb = new StringBuilder("DEBUG surfaceY=" + surface + " biome=" + src.getBiomeAtBlock(wx, wz).unwrapKey().map(k -> k.location().toString()).orElse("?") + " :");
        for (int y = surface + 3; y >= surface - 3; y--) sb.append(" y" + y + "=" + NovigenTestBlocks.name(states[y + 96].getBlock()));
        System.out.println(sb);
        var biome = src.getBiomeAtBlock(wx, wz);
        var cover = BiomeTrees.foliageFor(biome);
        System.out.println("DEBUG foliageFor=" + (cover == null ? "null" : cover.kinds().length + " kinds, " + cover.perColumn() + " per column") + " rule=" + BiomeTrees.ruleFor(biome) + " covers=" + BiomeTrees.covers(biome) + " notGrown=" + BiomeTrees.notGrown().size());
        int hits = 0;
        for (int dx = 0; dx < 64; dx++) for (int dz = 0; dz < 64; dz++) if (cover != null && FoliageCover.at(SEED, wx + dx, 70, wz + dz, Blocks.GRASS_BLOCK.defaultBlockState(), cover) != null) hits++;
        System.out.println("DEBUG foliage hits in 64x64: " + hits);
    }

    @Test
    void dumpArea() throws Exception {
        int x0 = Integer.parseInt(System.getenv("MATCH_X0"));
        int z0 = Integer.parseInt(System.getenv("MATCH_Z0"));
        int w = Integer.parseInt(System.getenv("MATCH_W"));
        int h = Integer.parseInt(System.getenv("MATCH_H"));
        boolean trees = !"0".equals(System.getenv("MATCH_TREES"));
        boolean foliage = !"0".equals(System.getenv("MATCH_FOLIAGE"));
        NovigenSeedTerrain.overrideExactDecoration("1".equals(System.getenv("MATCH_DECORATE")) ? Boolean.TRUE : null);
        try (java.io.Writer out = java.nio.file.Files.newBufferedWriter(Paths.get(System.getenv("MATCH_OUT")))) {
            Dump sink = new Dump(out, x0, z0, x0 + w - 1, z0 + h - 1);
            for (int ox = Math.floorDiv(x0, 128) * 128; ox <= x0 + w - 1; ox += 128) {
                for (int oz = Math.floorDiv(z0, 128) * 128; oz <= z0 + h - 1; oz += 128) {
                    terrain.buildTile(ox, oz, 128, 1, new TerrainSettings(false, trees, true, foliage), sink);
                }
            }
        }
        long[] t = NovigenSeedTerrain.decorationTotals();
        System.out.println("MATCH dump written, biome source " + terrain.biomeDescription() + "; exact decoration " + t[1] + " tile chunks in " + t[0] / 1_000_000 + " ms");
    }

    /**
     * Wall time of {@code MATCH_TILES} tiles (128 blocks, 8x8 chunks, from MATCH_X0/MATCH_Z0 in a row) built on {@code MATCH_THREADS} threads: how the exact decoration
     * scales over cores. Needs MATCH_OUT set (any value) like the other tests here, MATCH_DECORATE=1 for the exact path.
     */
    @Test
    void scaling() throws Exception {
        String tilesEnv = System.getenv("MATCH_TILES");
        org.junit.jupiter.api.Assumptions.assumeTrue(tilesEnv != null, "MATCH_TILES not set");
        int tiles = Integer.parseInt(tilesEnv);
        int threads = Integer.parseInt(System.getenv().getOrDefault("MATCH_THREADS", "1"));
        int x0 = Integer.parseInt(System.getenv().getOrDefault("MATCH_X0", "0"));
        int z0 = Integer.parseInt(System.getenv().getOrDefault("MATCH_Z0", "0"));
        NovigenSeedTerrain.overrideExactDecoration("1".equals(System.getenv("MATCH_DECORATE")) ? Boolean.TRUE : null);
        SeedTerrain.ColumnSink sink = new SeedTerrain.ColumnSink() {
            public boolean wantsChunk(int x, int z) { return true; }
            public void column(int wx, int wz, int stride, ColumnSpans spans) {}
            public void chunkFinished(int x, int z) {}
        };
        TerrainSettings settings = new TerrainSettings(false, true, true, true);
        terrain.buildTile(x0 - 128, z0, 128, 1, settings, sink); // warm up (class loading, caches)
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        long started = System.nanoTime();
        Thread[] pool = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            pool[t] = new Thread(() -> {
                int i;
                while ((i = next.getAndIncrement()) < tiles) terrain.buildTile(x0 + (i % 8) * 128, z0 + (i / 8) * 128, 128, 1, settings, sink);
            });
            pool[t].start();
        }
        for (Thread t : pool) t.join();
        long ms = (System.nanoTime() - started) / 1_000_000;
        System.out.println("MATCH scaling " + tiles + " tiles (" + tiles * 64 + " chunks) on " + threads + " threads: " + ms + " ms = " + (ms * threads / (tiles * 64.0)) + " ms of thread time per chunk, " + (tiles * 64 * 1000.0 / ms) + " chunks/s");
    }
}
