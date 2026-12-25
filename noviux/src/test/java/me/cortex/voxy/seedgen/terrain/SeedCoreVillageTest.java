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
class SeedCoreVillageTest {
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


    @Test
    void everyVillageStandsInTheWholeChunks() {
        RealStructureWorld world = terrain.realStructures();
        assertNotNull(world);
        me.cortex.voxy.seedgen.core.SeedCore core = terrain.core(net.minecraft.world.level.Level.OVERWORLD, net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION_TYPE, new net.minecraft.resources.ResourceLocation("novigen", "overworld")), true, 1L << 30);
        int villages = 0, empty = 0;
        for (StructureStart village : world.startsWithin(-120, -120, 120, 120)) {
            String name = String.valueOf(world.structureRegistry().getKey(village.getStructure()));
            if (!name.contains("village")) continue;
            villages++;
            net.minecraft.core.BlockPos c = village.getBoundingBox().getCenter();
            int cx = c.getX() >> 4, cz = c.getZ() >> 4;
            core.make(cx - 3, cz - 3, 7, 0L);
            int man = 0;
            for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
                net.minecraft.world.level.chunk.ChunkAccess ch = core.chunk(x, z);
                for (int bx = 0; bx < 16; bx++) for (int bz = 0; bz < 16; bz++) {
                    int y = ch.getMaxBuildHeight() - 1;
                    while (y > ch.getMinBuildHeight() && ch.getBlockState(new net.minecraft.core.BlockPos(bx, y, bz)).isAir()) y--;
                    String id = ch.getBlockState(new net.minecraft.core.BlockPos(bx, y, bz)).getBlock().getDescriptionId();
                    if (id.contains("planks") || id.contains("stairs") || id.contains("door") || id.contains("glass") || id.contains("hay") || id.contains("bell") || id.contains("terracotta") || id.contains("sandstone") || id.contains("cobblestone")) man++;
                }
            }
            System.out.println("CORE VILLAGE " + name + " at " + c + " pieces " + village.getPieces().size() + " buildingTops " + man);
            if (man < 30) empty++;
        }
        System.out.println("CORE VILLAGES " + villages + " empty " + empty);
        assertTrue(villages > 0);
        assertEquals(0, empty, "villages without buildings");
    }
}
