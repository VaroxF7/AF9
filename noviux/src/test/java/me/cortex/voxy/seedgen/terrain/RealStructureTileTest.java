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
 * SeedGen's far terrain builds the structures of a Novigen world the way the real chunks do: real structure starts (vanilla's jigsaw assembly over Novigen's own generator),
 * the real foundations in the ground, the real pieces placed by their own code. This builds a tile around a real village from the seed alone (no level, no server) and
 * looks at what it holds.
 */
class RealStructureTileTest {
    private static final long SEED = 5807981371709050635L;
    private static NovigenSeedTerrain terrain;
    private static RegistryAccess.Frozen registries;

    @BeforeAll
    static void load() throws Exception {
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
        PackRepository packs = new PackRepository(new ServerPacksSource());
        packs.reload();
        packs.setSelected(packs.getAvailableIds());
        List<PackResources> opened = new ArrayList<>(packs.openAllSelected());
        // the data of the novigen mod, from the jar (or class folders) on the class path, as the game reads a mod's data
        Path jar = Paths.get(novigen.worldgen.NovigenBiomeSource.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path root = Files.isDirectory(jar) ? jar : FileSystems.newFileSystem(jar).getPath("/");
        opened.add(new PathPackResources("novigen", root, false));
        CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, opened);
        RegistryAccess.Frozen builtIn = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        registries = RegistryDataLoader.load(resources, builtIn, RegistryDataLoader.WORLDGEN_REGISTRIES.stream().filter(d -> !d.key().location().getPath().equals("worldgen/world_preset")).toList());
        registries.registries().forEach(e -> bindTags(e, resources));
        ClientWorldgen.useForTests(registries, resources);
        Holder<NoiseGeneratorSettings> noise = registries.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        me.cortex.voxy.seedgen.gpu.GroundAhead.force(false);
        terrain = NovigenSeedTerrain.create(SEED, true, registries, registries, noise, -96, 608, 63, null);
    }

    private static <T> void bindTags(RegistryAccess.RegistryEntry<T> entry, ResourceManager resources) {
        Registry<T> registry = entry.value();
        ResourceKey<? extends Registry<T>> key = registry.key();
        @SuppressWarnings({"unchecked", "rawtypes"})
        TagLoader<Holder<T>> loader = new TagLoader((id) -> registry.getHolder(ResourceKey.create(key, (ResourceLocation) id)), TagManager.getTagDir(key));
        Map<TagKey<T>, List<Holder<T>>> bound = new HashMap<>();
        loader.loadAndBuild(resources).forEach((id, holders) -> bound.put(TagKey.create(key, id), List.copyOf(holders)));
        registry.bindTags(bound);
    }

    /** the tile's columns: for each, the whole block list (bottom to top) */
    private static final class Tile implements SeedTerrain.ColumnSink {
        final Map<Long, List<BlockState>> blocks = new HashMap<>();
        final Map<Long, Integer> tops = new HashMap<>();

        public boolean wantsChunk(int x, int z) {
            return true;
        }

        public void column(int wx, int wz, int stride, ColumnSpans spans) {
            List<BlockState> states = new ArrayList<>();
            int top = Integer.MIN_VALUE;
            for (int i = 0; i < spans.count(); i++) {
                for (int y = spans.bottom(i); y < spans.top(i); y++) states.add(spans.state(i));
                if (!spans.state(i).isAir()) top = Math.max(top, spans.top(i));
            }
            this.blocks.put(((long) wx << 32) ^ (wz & 0xffffffffL), states);
            this.tops.put(((long) wx << 32) ^ (wz & 0xffffffffL), top);
        }

        public void chunkFinished(int x, int z) {
        }
    }

    private static Tile build(int originX, int originZ, boolean structures) {
        Tile tile = new Tile();
        terrain.buildTile(originX, originZ, 128, 1, new TerrainSettings(structures, false, false, false), tile);
        return tile;
    }

    @Test
    void aRealVillageStandsInTheTile() {
        assertNotNull(terrain, "terrain");
        assertTrue(terrain.usesRealStructures(), "the real structure layout is set up");
        RealStructureWorld world = terrain.realStructures();
        StructureStart village = null;
        for (StructureStart start : world.startsWithin(-120, -120, 120, 120)) {
            String id = String.valueOf(world.structureRegistry().getKey(start.getStructure()));
            if (id.contains("village")) {
                village = start;
                break;
            }
        }
        assertNotNull(village, "a village in 240x240 chunks");
        int centreX = village.getBoundingBox().getCenter().getX();
        int centreZ = village.getBoundingBox().getCenter().getZ();
        int originX = Math.floorDiv(centreX, 128) * 128;
        int originZ = Math.floorDiv(centreZ, 128) * 128;
        long startedAt = System.nanoTime();
        Tile with = build(originX, originZ, true);
        long withMs = (System.nanoTime() - startedAt) / 1_000_000L;
        Tile without = build(originX, originZ, false);
        long different = 0;
        long columns = 0;
        Map<String, Integer> added = new java.util.TreeMap<>();
        for (Map.Entry<Long, List<BlockState>> entry : with.blocks.entrySet()) {
            columns++;
            List<BlockState> other = without.blocks.get(entry.getKey());
            if (!entry.getValue().equals(other)) {
                different++;
                BlockState topWith = entry.getValue().isEmpty() ? Blocks.AIR.defaultBlockState() : entry.getValue().get(entry.getValue().size() - 1);
                added.merge(topWith.getBlock().getDescriptionId(), 1, Integer::sum);
            }
        }
        System.out.println("REAL STRUCTURES tile " + originX + "," + originZ + " village " + world.structureRegistry().getKey(village.getStructure()) + " pieces " + village.getPieces().size()
                + ": " + different + " of " + columns + " columns differ from the ground without structures, built in " + withMs + " ms; tops " + added);
        assertTrue(different > 500, "a village changes many columns, saw " + different);
        // deterministic: the same tile again is the very same blocks
        Tile again = build(originX, originZ, true);
        int unequal = 0; String firstDiff = null;
        for (Map.Entry<Long, List<BlockState>> e : with.blocks.entrySet()) {
            List<BlockState> o2 = again.blocks.get(e.getKey());
            if (!e.getValue().equals(o2)) {
                unequal++;
                if (firstDiff == null) {
                    int k = 0;
                    List<BlockState> a = e.getValue();
                    while (o2 != null && k < a.size() && k < o2.size() && a.get(k).equals(o2.get(k))) k++;
                    firstDiff = "column key " + e.getKey() + " first differs at index " + k + ": " + (k < a.size() ? a.get(k) : "end") + " vs " + (o2 == null ? "no column" : k < o2.size() ? o2.get(k) : "end");
                }
            }
        }
        assertTrue(unequal == 0 && with.blocks.size() == again.blocks.size(), "the same tile twice: " + unequal + " of " + with.blocks.size() + " columns differ (" + again.blocks.size() + " the second time); " + firstDiff);
        // a village has buildings: some columns are far above the natural ground
        int tall = 0;
        for (Map.Entry<Long, Integer> e : with.tops.entrySet()) {
            Integer plain = without.tops.get(e.getKey());
            if (plain != null && e.getValue() > plain + 3) tall++;
        }
        System.out.println("REAL STRUCTURES columns more than 3 blocks above the plain ground " + tall);
        assertTrue(tall > 100, "buildings stand above the ground, saw " + tall);
    }
}
