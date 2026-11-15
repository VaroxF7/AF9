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

    /** the world's own datapacks folder (single player), null on a server */
    public static java.nio.file.Path worldDatapackDir() {
        try {
            var server = Minecraft.getInstance().getSingleplayerServer();
            return server == null ? null : server.getWorldPath(LevelResource.DATAPACK_DIR);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** identifies the world for caches that depend on its datapacks */
    public static String worldKey() {
        try {
            var server = Minecraft.getInstance().getSingleplayerServer();
            return server == null ? "remote" : server.getWorldPath(LevelResource.ROOT).toString();
        } catch (RuntimeException e) {
            return "unknown";
        }
    }

    /** the datapack ids the single player world has enabled (level.dat DataPacks.Enabled), null when unknown */
    public static java.util.List<String> enabledDataPacks() {
        CompoundTag data = levelData();
        if (data == null || !data.contains("DataPacks", Tag.TAG_COMPOUND)) return null;
        CompoundTag packs = data.getCompound("DataPacks");
        if (!packs.contains("Enabled", Tag.TAG_LIST)) return null;
        var list = packs.getList("Enabled", Tag.TAG_STRING);
        var out = new java.util.ArrayList<String>();
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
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
        Long seed = currentSeed();
        if (seed == null) return null;
        if (isRwg2(dimension)) {
            try {
                CompoundTag generator = generatorOf(dimension);
                if (generator == null) generator = new CompoundTag();
                boolean continental = true;
                if (generator.contains("biome_source", Tag.TAG_COMPOUND) && generator.getCompound("biome_source").contains("continental")) {
                    continental = generator.getCompound("biome_source").getBoolean("continental");
                }
                var level = Minecraft.getInstance().level;
                if (level == null) return null;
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
                if (noise == null) return null;
                return me.cortex.voxy.seedgen.terrain.Rwg2Terrain.create(seed, continental, level.registryAccess(), noise, minY, height, sea);
            } catch (LinkageError | RuntimeException e) {
                VoxySeedGen.LOGGER.warn("Could not build the rwg2 terrain: {}", e.toString());
                return null;
            }
        }
        //any other world: run the world's real ChunkGenerator on a private client side copy (picks up TerraBlender, Tectonic, Terralith, BOP and every other mod that hooks worldgen)
        var generic = clientChunkTerrain(dimension, seed);
        if (generic != null) return generic;
        WorldBasis basis = basisFor(dimension);
        return basis == null ? null : me.cortex.voxy.seedgen.terrain.SeedTerrain.createOrNull(basis);
    }

    /** true when terrainFor fell back to SeedGen's analytic vanilla predictor (which cannot follow code-altering worldgen mods) */
    public static boolean isAnalytic(me.cortex.voxy.seedgen.terrain.TileGenerator terrain) {
        return terrain instanceof me.cortex.voxy.seedgen.terrain.SeedTerrain;
    }

    private static me.cortex.voxy.seedgen.terrain.TileGenerator clientChunkTerrain(ResourceKey<Level> dimension, long seed) {
        try {
            var access = me.cortex.voxy.seedgen.terrain.ClientWorldgen.get();
            if (access == null) return null;
            net.minecraft.world.level.chunk.ChunkGenerator generator = null;
            CompoundTag tag = generatorOf(dimension);
            if (tag != null) {
                var parsed = net.minecraft.world.level.chunk.ChunkGenerator.CODEC.parse(net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, access), tag);
                generator = parsed.result().orElse(null);
            }
            if (generator == null) {
                var stems = me.cortex.voxy.seedgen.terrain.ClientWorldgen.dimensions();
                if (stems != null) {
                    var stem = stems.get(ResourceKey.create(net.minecraft.core.registries.Registries.LEVEL_STEM, dimension.location()));
                    if (stem != null) generator = stem.generator();
                }
            }
            if (!(generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise)) return null;
            var settings = noise.generatorSettings().value();
            var randomState = net.minecraft.world.level.levelgen.RandomState.create(settings, access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), seed);
            int minY = settings.noiseSettings().minY();
            int height = settings.noiseSettings().height();
            VoxySeedGen.LOGGER.info("Voxy SeedGen: running the world's own {} on the client for {} (seed {}, y {}..{}, sea level {})", generator.getClass().getSimpleName(), dimension.location(), seed, minY, minY + height, generator.getSeaLevel());
            return new me.cortex.voxy.seedgen.terrain.ClientChunkTerrain(seed, generator, randomState, access, dimension, minY, height);
        } catch (LinkageError | RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Could not build the client side chunk generator: {}", e.toString());
            return null;
        }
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
