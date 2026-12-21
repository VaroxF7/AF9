package me.cortex.voxy.seedgen;

import me.cortex.voxy.seedgen.terrain.GeneratorColumnAdapter;
import me.cortex.voxy.seedgen.terrain.WorldBasis;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the world seed comes from without asking a server to do anything: a seed typed with the seedgen seed command, or the seed stored in the
 * level.dat of the single player world that is open (a file read on the calling thread; only the world folder path is taken from the integrated
 * server object, nothing is ticked, queued or changed on it).
 */
public final class SeedSource {
    private SeedSource() {}

    private static volatile Long typedSeed;
    public static volatile String lastError;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(SeedSource.class);
    private static final Map<ResourceKey<Level>, WorldBasis> CACHE = new ConcurrentHashMap<>();
    private static volatile Object cacheOwner;

    public static void typeSeed(long seed) {
        typedSeed = seed;
        CACHE.clear();
    }

    public static void forget() {
        typedSeed = null;
        CACHE.clear();
    }

    public static Long currentSeed() {
        Long typed = typedSeed;
        if (typed != null) return typed;
        CompoundTag gen = worldGen();
        if (gen != null && gen.contains("seed", Tag.TAG_LONG)) return gen.getLong("seed");
        return null;
    }

    /** a server sent new world generation settings (SeedNet): drop what was built from the old ones */
    public static void sharedSettingsChanged() {
        CACHE.clear();
    }

    /**
     * WorldGenSettings of the world being played: the open single player world's level.dat, otherwise what the server shared on joining
     * ({@link me.cortex.voxy.seedgen.net.SeedNet}); null when neither is known
     */
    private static CompoundTag worldGen() {
        CompoundTag data = levelData();
        if (data != null && data.contains("WorldGenSettings", Tag.TAG_COMPOUND)) return data.getCompound("WorldGenSettings");
        if (Minecraft.getInstance().getSingleplayerServer() != null) return null;
        return me.cortex.voxy.seedgen.net.SharedSeed.worldGen();
    }

    private static CompoundTag levelData() {
        try {
            var server = Minecraft.getInstance().getSingleplayerServer();
            if (server == null) return null;
            File dat = server.getWorldPath(LevelResource.LEVEL_DATA_FILE).toFile();
            if (!dat.isFile()) return null;
            CompoundTag root = NbtIo.readCompressed(dat);
            return root.contains("Data", Tag.TAG_COMPOUND) ? root.getCompound("Data") : null;
        } catch (Exception e) {
            VoxySeedGen.LOGGER.warn("Could not read level.dat: {}", e.toString());
            return null;
        }
    }

    /** the folder with the saved chunks of the dimension, empty when the world is on a server */
    public static java.util.Optional<java.nio.file.Path> savedRegions(ResourceKey<Level> dimension) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return java.util.Optional.empty();
        return java.util.Optional.of(net.minecraft.world.level.dimension.DimensionType.getStorageFolder(dimension, server.getWorldPath(LevelResource.ROOT)).resolve("region"));
    }

    /** whether structures generate in the world being played (its "Generate Structures" option); true when that is not known */
    public static boolean generatesStructures() {
        CompoundTag gen = worldGen();
        return gen == null || !gen.contains("generate_features") || gen.getBoolean("generate_features");
    }

    /** the noise settings the dimension of the open single player world uses (overworld, amplified, large_biomes, ...), vanilla's default when unknown */
    private static ResourceLocation settingsOf(ResourceKey<Level> dimension) {
        ResourceLocation fallback = dimension.equals(Level.NETHER) ? new ResourceLocation("nether") : dimension.equals(Level.END) ? new ResourceLocation("end") : new ResourceLocation("overworld");
        CompoundTag gen = worldGen();
        if (gen == null) return fallback;
        CompoundTag dims = gen.getCompound("dimensions");
        CompoundTag dim = dims.getCompound(dimension.location().toString());
        CompoundTag generator = dim.getCompound("generator");
        if (generator.contains("settings", Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(generator.getString("settings"));
            if (id != null) return id;
        }
        return fallback;
    }

    /** the generator tag of the dimension in level.dat (type, settings, biome_source), null when unknown */
    private static CompoundTag generatorOf(ResourceKey<Level> dimension) {
        CompoundTag gen = worldGen();
        if (gen == null) return null;
        CompoundTag dims = gen.getCompound("dimensions");
        CompoundTag dim = dims.getCompound(dimension.location().toString());
        return dim.contains("generator", Tag.TAG_COMPOUND) ? dim.getCompound("generator") : null;
    }

    /**
     * novigen runs on both sides, so it works in single player and on servers: in single player the generator type comes from level.dat; on a server the client
     * cannot see it, so an overworld counts as novigen whenever the novigen mod is installed on the client too (the pack that joins such a server has it) and the
     * seed was typed (/voxy seedgen seed). novigen's settings (novigen-common.toml) must match the server's, they are read from the client's own copy.
     */
    private static boolean isNovigen(ResourceKey<Level> dimension) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("novigen")) return false;
        CompoundTag generator = generatorOf(dimension);
        if (generator != null) {
            String type = generator.getString("type");
            // "rwg2:" = worlds saved before the rename to Novigen
            return type.startsWith("novigen:") || type.startsWith("rwg2:");
        }
        return dimension.equals(Level.OVERWORLD) && typedSeed != null;
    }

    public static boolean usesNovigen(net.minecraft.world.level.Level level) {
        return level != null && isNovigen(level.dimension());
    }

    /**
     * Returns the integrated {@link ServerLevel} for {@code dimension} in single player, or {@code null} in multiplayer. Also null while the integrated
     * world is shared with other players (opened to LAN, hosted through Essential, or anyone else online): building LODs from real chunks then runs
     * on the server that every player's chunks come from and starved it (TPS 3 in an Essential-hosted world), so the host then builds from the seed
     * like every other player does.
     */
    public static ServerLevel serverLevelFor(ResourceKey<Level> dimension) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || dimension == null) {
            return null;
        }
        var server = client.getSingleplayerServer();
        if (server == null || sharedWithOthers(server)) return null;
        return server.getLevel(dimension);
    }

    /** the integrated server is open to other players (published) or has more than one player online */
    public static boolean sharedWithOthers(net.minecraft.client.server.IntegratedServer server) {
        return server.isPublished() || server.getPlayerCount() > 1;
    }

    /** true while this game hosts a world other players are in (or can join) */
    public static boolean hostingOthers() {
        var server = Minecraft.getInstance().getSingleplayerServer();
        return server != null && sharedWithOthers(server);
    }

    /** True when ephemeral real-chunk generation is available via an integrated {@link ServerLevel}. */
    public static boolean canRunRealChunks(ResourceKey<Level> dimension) {
        return serverLevelFor(dimension) != null;
    }

    /** true when a terrain predictor or real-chunk pipeline can be built for this dimension */
    public static boolean canBuild(ResourceKey<Level> dimension) {
        if (canRunRealChunks(dimension)) return true;
        if (currentSeed() == null) return false;
        return isNovigen(dimension) || basisFor(dimension) != null;
    }

    /** the terrain predictor for the dimension (used for coarse far rings and multiplayer client-only fills) */
    public static me.cortex.voxy.seedgen.terrain.TileGenerator terrainFor(ResourceKey<Level> dimension) {
        lastError = null;
        ServerLevel serverLevel = serverLevelFor(dimension);
        Long seed = currentSeed();
        if (seed == null && serverLevel != null) {
            seed = serverLevel.getSeed();
        }
        if (seed == null) {
            lastError = "currentSeed is null";
            return null;
        }
        if (isNovigen(dimension)) {
            try {
                CompoundTag generator = generatorOf(dimension);
                if (generator == null) generator = new CompoundTag();
                boolean continental = true;
                if (generator.contains("biome_source", Tag.TAG_COMPOUND) && generator.getCompound("biome_source").contains("continental")) {
                    continental = generator.getCompound("biome_source").getBoolean("continental");
                }
                var level = Minecraft.getInstance().level;
                if (level == null) {
                    return serverLevel != null ? new GeneratorColumnAdapter(serverLevel) : null;
                }
                // biomes are placed from the registry the server synced (its own biome list); settings and biome features come from the client's own copy of the worldgen data
                net.minecraft.core.RegistryAccess worldAccess = level.registryAccess();
                net.minecraft.core.RegistryAccess access = me.cortex.voxy.seedgen.terrain.ClientWorldgen.get();
                if (access == null) access = worldAccess;
                int minY = level.getMinBuildHeight();
                int height = level.getHeight();
                int sea = 63;
                net.minecraft.core.Holder<net.minecraft.world.level.levelgen.NoiseGeneratorSettings> noise = null;
                var settingsId = ResourceLocation.tryParse(generator.contains("settings") ? generator.getString("settings") : "minecraft:overworld");
                var reg = access.registry(net.minecraft.core.registries.Registries.NOISE_SETTINGS);
                if (settingsId != null && reg.isPresent()) {
                    var settings = reg.get().get(settingsId);
                    if (settings != null) {
                        noise = reg.get().getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.NOISE_SETTINGS, settingsId)).orElse(null);
                        // minY and height stay the level's own: Novigen worlds can be deeper than the noise settings (dimension type novigen:overworld)
                        sea = settings.seaLevel();
                    }
                }
                if (noise == null && reg.isPresent()) {
                    noise = reg.get().getHolder(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD).orElse(null);
                }
                if (noise == null) {
                    if (serverLevel != null) {
                        return new GeneratorColumnAdapter(serverLevel);
                    }
                    lastError = "noise settings holder is null";
                    return null;
                }
                WorldBasis basis = null;
                try {
                    basis = basisFor(dimension);
                } catch (Throwable t) {
                    LOG.warn("Could not build WorldBasis for novigen structures: {}", t.toString());
                }
                return me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain.create(seed, continental, worldAccess, access, noise, minY, height, sea, basis);
            } catch (Throwable e) {
                if (serverLevel != null) {
                    LOG.warn("Falling back to GeneratorColumnAdapter for novigen coarse rings: {}", e.toString());
                    return new GeneratorColumnAdapter(serverLevel);
                }
                lastError = e.toString();
                LOG.error("Could not build the novigen terrain", e);
                return null;
            }
        }
        WorldBasis basis = basisFor(dimension);
        if (basis == null) {
            if (serverLevel != null) {
                return new GeneratorColumnAdapter(serverLevel);
            }
            lastError = "basisFor(" + dimension.location() + ") is null (isNovigen=false)";
            return null;
        }
        me.cortex.voxy.seedgen.terrain.TileGenerator st = me.cortex.voxy.seedgen.terrain.SeedTerrain.createOrNull(basis);
        if (st == null) {
            if (serverLevel != null) {
                return new GeneratorColumnAdapter(serverLevel);
            }
            lastError = "SeedTerrain.createOrNull returned null";
        }
        return st;
    }

    public static WorldBasis basisFor(ResourceKey<Level> dimension) {
        Long seed = currentSeed();
        if (seed == null) return null;
        var cached = CACHE.get(dimension);
        if (cached != null && cached.seed() == seed) return cached;
        WorldBasis basis = WorldBasis.fromSeed(dimension, seed, settingsOf(dimension));
        if (basis != null) CACHE.put(dimension, basis);
        return basis;
    }
}
