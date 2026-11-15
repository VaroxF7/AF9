package me.cortex.voxy.seedgen;

import me.cortex.voxy.seedgen.terrain.WorldBasis;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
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
        CompoundTag data = levelData();
        if (data == null) return null;
        CompoundTag gen = data.contains("WorldGenSettings", Tag.TAG_COMPOUND) ? data.getCompound("WorldGenSettings") : null;
        if (gen != null && gen.contains("seed", Tag.TAG_LONG)) return gen.getLong("seed");
        return null;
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

    /** the noise settings the dimension of the open single player world uses (overworld, amplified, large_biomes, ...), vanilla's default when unknown */
    private static ResourceLocation settingsOf(ResourceKey<Level> dimension) {
        ResourceLocation fallback = dimension.equals(Level.NETHER) ? new ResourceLocation("nether") : dimension.equals(Level.END) ? new ResourceLocation("end") : new ResourceLocation("overworld");
        CompoundTag data = levelData();
        if (data == null || !data.contains("WorldGenSettings", Tag.TAG_COMPOUND)) return fallback;
        CompoundTag dims = data.getCompound("WorldGenSettings").getCompound("dimensions");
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
        CompoundTag data = levelData();
        if (data == null || !data.contains("WorldGenSettings", Tag.TAG_COMPOUND)) return null;
        CompoundTag dims = data.getCompound("WorldGenSettings").getCompound("dimensions");
        CompoundTag dim = dims.getCompound(dimension.location().toString());
        return dim.contains("generator", Tag.TAG_COMPOUND) ? dim.getCompound("generator") : null;
    }

    /**
     * rwg2 runs on both sides, so it works in single player and on servers: in single player the generator type comes from level.dat; on a server the client
     * cannot see it, so an overworld counts as rwg2 whenever the rwg2 mod is installed on the client too (the pack that joins such a server has it) and the
     * seed was typed (/voxy seedgen seed). rwg2's settings (rwg2-common.toml) must match the server's, they are read from the client's own copy.
     */
    private static boolean isRwg2(ResourceKey<Level> dimension) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("rwg2")) return false;
        CompoundTag generator = generatorOf(dimension);
        if (generator != null) return generator.getString("type").startsWith("rwg2:");
        return dimension.equals(Level.OVERWORLD) && typedSeed != null;
    }

    public static boolean usesRwg2(net.minecraft.world.level.Level level) {
        return level != null && isRwg2(level.dimension());
    }

    /** true when a terrain predictor can be built for this dimension (a known seed and either vanilla/data-driven worldgen or rwg2) */
    public static boolean canBuild(ResourceKey<Level> dimension) {
        if (currentSeed() == null) return false;
        return isRwg2(dimension) || basisFor(dimension) != null;
    }

    /** the terrain predictor for the dimension, built entirely on the client (nothing is asked of a server) */
    public static me.cortex.voxy.seedgen.terrain.TileGenerator terrainFor(ResourceKey<Level> dimension) {
        lastError = null;
        Long seed = currentSeed();
        if (seed == null) {
            lastError = "currentSeed is null";
            return null;
        }
        if (isRwg2(dimension)) {
            try {
                CompoundTag generator = generatorOf(dimension);
                if (generator == null) generator = new CompoundTag();
                boolean continental = true;
                if (generator.contains("biome_source", Tag.TAG_COMPOUND) && generator.getCompound("biome_source").contains("continental")) {
                    continental = generator.getCompound("biome_source").getBoolean("continental");
                }
                var level = Minecraft.getInstance().level;
                if (level == null) {
                    lastError = "client level is null";
                    return null;
                }
                int minY = level.getMinBuildHeight();
                int height = level.getHeight();
                int sea = 63;
                net.minecraft.core.Holder<net.minecraft.world.level.levelgen.NoiseGeneratorSettings> noise = null;
                var settingsId = ResourceLocation.tryParse(generator.contains("settings") ? generator.getString("settings") : "minecraft:overworld");
                if (settingsId != null) {
                    var reg = level.registryAccess().registry(net.minecraft.core.registries.Registries.NOISE_SETTINGS);
                    if (reg.isPresent()) {
                        var settings = reg.get().get(settingsId);
                        if (settings != null) {
                            noise = reg.get().getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.NOISE_SETTINGS, settingsId)).orElse(null);
                            minY = settings.noiseSettings().minY();
                            height = settings.noiseSettings().height();
                            sea = settings.seaLevel();
                        }
                    }
                }
                if (noise == null) {
                    var reg = level.registryAccess().registry(net.minecraft.core.registries.Registries.NOISE_SETTINGS);
                    if (reg.isPresent()) noise = reg.get().getHolder(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD).orElse(null);
                }
                if (noise == null) {
                    lastError = "noise settings holder is null";
                    return null;
                }
                WorldBasis basis = null;
                try {
                    basis = basisFor(dimension);
                } catch (Throwable t) {
                    LOG.warn("Could not build WorldBasis for rwg2 structures: {}", t.toString());
                }
                return me.cortex.voxy.seedgen.terrain.Rwg2Terrain.create(seed, continental, level.registryAccess(), noise, minY, height, sea, basis);
            } catch (Throwable e) {
                lastError = e.toString();
                LOG.error("Could not build the rwg2 terrain", e);
                return null;
            }
        }
        WorldBasis basis = basisFor(dimension);
        if (basis == null) {
            lastError = "basisFor(" + dimension.location() + ") is null (isRwg2=false)";
            return null;
        }
        me.cortex.voxy.seedgen.terrain.TileGenerator st = me.cortex.voxy.seedgen.terrain.SeedTerrain.createOrNull(basis);
        if (st == null) lastError = "SeedTerrain.createOrNull returned null";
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
