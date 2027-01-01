package com.ashfall.lod.seedgen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import com.ashfall.lod.mixin.NamedHolderSetInvoker;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.services.ServicesKeySet;
import net.minecraft.SystemReport;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.Services;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggingLevelLoadListener;
import net.minecraft.server.notifications.EmptyNotificationService;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ProfileResolver;
import net.minecraft.server.players.UserNameToIdResolver;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.util.debugchart.LocalSampleLogger;
import net.minecraft.util.debugchart.SampleLogger;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.StructureModifier;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The world of a server the player is on, as far as its generator goes: made from the seed and the player's own mods, because a server sends neither its
 * generator nor its data packs. It is a server object that is never started: nothing ticks, nobody joins, no event is sent to other mods, and its folder is a
 * temporary one. Only {@link SeedTile} uses its levels.
 *
 * <p>The player's game stays as the server set it up. In particular the block tags the server sent are kept, the ones read here only go into this world.
 */
final class SeedWorld extends MinecraftServer {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen");
    private static final Services NO_SERVICES = new Services(null, ServicesKeySet.EMPTY, null, new NoNames(), new NoProfiles());

    private final LevelStorageSource.LevelStorageAccess storage;
    private final Path folder;
    /** The one thread that makes and closes levels: they refuse to be closed by another than the one that made them. */
    private final ExecutorService owner;
    private final Map<ResourceKey<Level>, ServerLevel> made = new ConcurrentHashMap<>();
    private final Set<ResourceKey<Level>> asked = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    /**
     * Reads the data of all mods and makes the world. The levels are made when they are first asked for.
     *
     * @param mainThread the thread of the running game; reload listeners of other mods expect it
     */
    static CompletableFuture<SeedWorld> open(long seed, Executor mainThread) {
        Executor background = Util.backgroundExecutor();
        return CompletableFuture.supplyAsync(() -> {
            try {
                return Files.createTempDirectory("ashfall-seedgen");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, background).thenCompose(folder -> {
            LevelStorageSource.LevelStorageAccess storage;
            try {
                storage = LevelStorageSource.createDefault(folder).createAccess("world");
            } catch (IOException e) {
                delete(folder);
                throw new UncheckedIOException(e);
            }
            PackRepository packs = ServerPacksSource.createPackRepository(storage);
            return load(packs, seed, background, mainThread)
                    .thenCompose(stem -> {
                        ExecutorService owner = Executors.newSingleThreadExecutor(work -> new SeedThread(work, "ashfall-seedgen-world", false));
                        return CompletableFuture.supplyAsync(() -> new SeedWorld(owner, folder, storage, packs, stem), owner).whenComplete((world, failure) -> {
                            if (failure != null) {
                                owner.shutdown();
                            }
                        });
                    })
                    .whenComplete((world, failure) -> {
                        if (failure != null) {
                            storage.safeClose();
                            delete(folder);
                        }
                    });
        });
    }

    /** What the game's {@link WorldLoader} does for a new world, except that nothing outside of the new registries is changed at the end. */
    private static CompletableFuture<WorldStem> load(PackRepository packs, long seed, Executor background, Executor mainThread) {
        WorldLoader.PackConfig config = new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true);
        return CompletableFuture.supplyAsync(config::createResourceManager, mainThread).thenComposeAsync(opened -> {
            WorldDataConfiguration data = opened.getFirst();
            CloseableResourceManager resources = opened.getSecond();
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
            tags.forEach(SeedWorld::fillNewTags);
            List<HolderLookup.RegistryLookup<?>> outer = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), tags);
            return RegistryDataLoader.load(resources, outer, RegistryDataLoader.WORLD_REGISTRIES, background, tags).thenComposeAsync(world -> {
                List<HolderLookup.RegistryLookup<?>> known = Stream.concat(outer.stream(), world.listRegistries()).toList();
                return RegistryDataLoader.load(resources, known, RegistryDataLoader.DIMENSION_REGISTRIES, background, tags).thenComposeAsync(dimensions -> {
                    WorldDimensions normal = HolderLookup.Provider.create(known.stream()).lookupOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
                    WorldDimensions.Complete complete = normal.bake(dimensions.lookupOrThrow(Registries.LEVEL_STEM));
                    LevelSettings settings = new LevelSettings("SeedGen", GameType.SPECTATOR, LevelSettings.DifficultySettings.DEFAULT, false, data);
                    LevelDataAndDimensions.WorldDataAndGenSettings made = new LevelDataAndDimensions.WorldDataAndGenSettings(
                            new PrimaryLevelData(settings, complete.specialWorldProperty(), complete.lifecycle()),
                            new WorldGenSettings(new WorldOptions(seed, true, false), normal));
                    LayeredRegistryAccess<RegistryLayer> all = layers.replaceFrom(RegistryLayer.WORLD, world, complete.dimensionsRegistryAccess());
                    return ReloadableServerResources.loadResources(resources, all, tags, data.enabledFeatures(), Commands.CommandSelection.DEDICATED,
                            LevelBasedPermissionSet.OWNER, background, mainThread).thenApply(managers -> new WorldStem(resources, managers, all, made));
                }, background);
            }, background).whenComplete((stem, failure) -> {
                if (failure != null) {
                    resources.close();
                }
            });
        }, background);
    }

    /**
     * Gives a tag its content if the running game does not have the tag. The game itself would now set the tags of all blocks, items and so on as they are in the
     * files here, but on a server the server's own tags count. Tags the server did send are shared with this world.
     */
    @SuppressWarnings("unchecked")
    private static <T> void fillNewTags(Registry.PendingTags<T> tags) {
        tags.contents().forEach((key, content) -> tags.lookup().get(key).filter(tag -> !tag.isBound())
                .ifPresent(tag -> ((NamedHolderSetInvoker<T>) tag).ashfall_lod$bind(content)));
    }

    private SeedWorld(ExecutorService owner, Path folder, LevelStorageSource.LevelStorageAccess storage, PackRepository packs, WorldStem stem) {
        super(Thread.currentThread(), storage, packs, stem, Optional.empty(), Proxy.NO_PROXY, DataFixers.getDataFixer(), NO_SERVICES,
                LoggingLevelLoadListener.forDedicatedServer(), false, new NotificationManager(), DEFAULT_MIN_REKEY_TIME_MS);
        // From here on every mod that asks for the running server on this thread gets this one, for example for its biomes or its seed.
        SeedThread.workFor(this);
        this.owner = owner;
        this.folder = folder;
        this.storage = storage;
        setPlayerList(new PlayerList(this, registries(), playerDataStorage, new EmptyNotificationService()) {});
        modify(registryAccess());
        terraBlender();
        // The search for strongholds asks the generator for biomes on threads that are not SeedGen's, so a generator that takes its seed from the running server
        // has to have it by now.
        long seed = getWorldGenSettings().options().seed();
        for (LevelStem dimension : registryAccess().lookupOrThrow(Registries.LEVEL_STEM)) {
            SeedFarTerrain far = SeedFarTerrain.of(dimension.generator());
            if (far != null) {
                far.biome(dimension.seedOverride().orElse(seed), 0, 0);
            }
        }
    }

    /** What NeoForge does when a server starts: the changes that mods make to biomes and structures. */
    private static void modify(RegistryAccess registries) {
        List<BiomeModifier> biomes = registries.lookupOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS).stream().toList();
        List<StructureModifier> structures = registries.lookupOrThrow(NeoForgeRegistries.Keys.STRUCTURE_MODIFIERS).stream().toList();
        registries.lookupOrThrow(Registries.BIOME).listElements()
                .forEach(biome -> biome.value().modifiableBiomeInfo().applyBiomeModifiers(biome, biomes, registries));
        registries.lookupOrThrow(Registries.LEVEL_STEM).forEach(dimension -> dimension.generator().refreshFeaturesPerStep());
        registries.lookupOrThrow(Registries.STRUCTURE).listElements()
                .forEach(structure -> structure.value().modifiableStructureInfo().applyStructureModifiers(registries, structure, structures));
    }

    /** TerraBlender mixes the biomes of other mods in when a server starts. It is told directly, because that event would reach every mod. */
    private void terraBlender() {
        if (ModList.get().isLoaded("terrablender")) {
            try {
                Class.forName("terrablender.util.LevelUtils").getMethod("initializeOnServerStart", MinecraftServer.class).invoke(null, this);
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("SeedGen cannot add the biomes of TerraBlender, the far land will differ from the server's", e);
            }
        }
    }

    private ServerLevel make(ResourceKey<Level> dimension) {
        ServerLevel level = made.get(dimension);
        if (level != null || closed) {
            return level;
        }
        LevelStem stem = registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(Registries.levelToLevelStem(dimension));
        if (stem == null) {
            return null;
        }
        boolean overworld = dimension == Level.OVERWORLD;
        if (!overworld) {
            // Features of some mods ask for the overworld.
            make(Level.OVERWORLD);
        }
        long start = System.nanoTime();
        var data = getWorldData().overworldData();
        level = new ServerLevel(this, Util.backgroundExecutor(), storage, overworld ? data : new DerivedLevelData(getWorldData(), data), dimension, stem,
                List.of(), overworld);
        made.put(dimension, level);
        LOGGER.info("SeedGen has the generator of {} after {} ms", dimension.identifier(), (System.nanoTime() - start) / 1_000_000);
        return level;
    }

    /** The level of a dimension, made on first use, or null if the player's mods do not know the dimension. Waits for it. */
    ServerLevel level(ResourceKey<Level> dimension) {
        return CompletableFuture.supplyAsync(() -> make(dimension), owner).join();
    }

    /** Like {@link #level}, but never waits: null while the level is still being made. */
    ServerLevel levelIfReady(ResourceKey<Level> dimension) {
        ServerLevel level = made.get(dimension);
        if (level == null && !closed && asked.add(dimension)) {
            owner.execute(() -> {
                try {
                    if (make(dimension) == null && !closed) {
                        LOGGER.info("SeedGen does not know the dimension {}, no mod here has it", dimension.identifier());
                    }
                } catch (RuntimeException e) {
                    LOGGER.error("SeedGen cannot make the generator of {}", dimension.identifier(), e);
                }
            });
        }
        return level;
    }

    /** Lets go of everything, soon. No {@link SeedTile} may run any more. */
    void dispose() {
        closed = true;
        owner.execute(() -> {
            for (ServerLevel level : made.values()) {
                try {
                    level.close();
                } catch (IOException | RuntimeException e) {
                    LOGGER.warn("Closing the generator of {}", level.dimension().identifier(), e);
                }
            }
            made.clear();
            getServerResources().close();
            storage.safeClose();
            delete(folder);
        });
        owner.shutdown();
    }

    private static void delete(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            LOGGER.debug("Cannot delete {}", folder, e);
        }
    }

    @Override
    public ServerLevel getLevel(ResourceKey<Level> dimension) {
        return made.get(dimension);
    }

    @Override
    public Iterable<ServerLevel> getAllLevels() {
        return made.values();
    }

    // Nothing below is ever asked for, because this server does not run.

    @Override
    protected boolean initServer() {
        throw new UnsupportedOperationException("This world is only for its generator");
    }

    @Override
    protected SampleLogger getTickTimeLogger() {
        return new LocalSampleLogger(1);
    }

    @Override
    public boolean isTickTimeLoggingEnabled() {
        return false;
    }

    @Override
    public SystemReport fillServerSystemReport(SystemReport report) {
        report.setDetail("Type", "SeedGen");
        return report;
    }

    @Override
    public boolean isHardcore() {
        return false;
    }

    @Override
    public LevelBasedPermissionSet operatorUserPermissions() {
        return LevelBasedPermissionSet.ALL;
    }

    @Override
    public PermissionSet getFunctionCompilationPermissions() {
        return LevelBasedPermissionSet.OWNER;
    }

    @Override
    public boolean shouldRconBroadcast() {
        return false;
    }

    @Override
    public boolean isDedicatedServer() {
        return false;
    }

    @Override
    public int getRateLimitPacketsPerSecond() {
        return 0;
    }

    @Override
    public int getCommandSpamThresholdSeconds() {
        return 0;
    }

    @Override
    public int getChatSpamThresholdSeconds() {
        return 0;
    }

    @Override
    public boolean useNativeTransport() {
        return false;
    }

    @Override
    public boolean isPublished() {
        return false;
    }

    @Override
    public boolean shouldInformAdmins() {
        return false;
    }

    @Override
    public boolean isSingleplayerOwner(NameAndId player) {
        return false;
    }

    @Override
    public int getMaxPlayers() {
        return 0;
    }

    private record NoProfiles() implements ProfileResolver {

        @Override
        public Optional<GameProfile> fetchByName(String name) {
            return Optional.empty();
        }

        @Override
        public Optional<GameProfile> fetchById(UUID id) {
            return Optional.empty();
        }
    }

    private record NoNames() implements UserNameToIdResolver {

        @Override
        public void add(NameAndId player) {
        }

        @Override
        public Optional<NameAndId> get(String name) {
            return Optional.empty();
        }

        @Override
        public Optional<NameAndId> get(UUID id) {
            return Optional.empty();
        }

        @Override
        public void resolveOfflineUsers(boolean value) {
        }

        @Override
        public void save() {
        }
    }
}
