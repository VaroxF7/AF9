package me.cortex.voxy.seedgen.core;

import java.io.File;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/**
 * The world SeedGen generates far terrain in: a {@link ServerLevel} made of nothing but the seed, the generator and the registries.
 *
 * <p>World generation code of the game and of mods is written against a real {@code WorldGenRegion} over a real {@code ServerLevel}: Dynamic Trees refuses to grow
 * anything when {@code getLevel()} is null, others test {@code instanceof WorldGenRegion}, ask the level for its dimension, its biomes or its structure templates.
 * An interface proxy cannot answer that, so this is a real subclass. Its constructor never runs ({@link Phantom}): there is no save folder, no chunk map, no ticking,
 * no threads and no player, and nothing here ever reaches the server of the world being played.
 */
public final class SeedLevel extends ServerLevel {
    private long worldSeed;
    private RegistryAccess access;
    private Holder<DimensionType> type;
    private ResourceKey<Level> key;
    private SeedChunkSource source;
    private SeedServer server;
    private StructureManager structures;
    private StructureTemplateManager templates;
    private BiomeManager biomeLookup;
    private SeedLight light;
    private LightChunkGetter unlit;
    private LevelData data;
    private RandomSource sharedRandom;
    private WorldBorder border;
    private int seaLevel;
    private DimensionDataStorage saved;
    /** the region the current thread decorates: what the level's own block and chunk getters answer from */
    private ThreadLocal<SeedRegion> current;

    private SeedLevel() {
        super(null, null, null, null, null, null, null, false, 0L, List.of(), false, null);
    }

    static SeedLevel create(long seed, RegistryAccess.Frozen access, ResourceKey<Level> key, Holder<DimensionType> type, ChunkGenerator generator, RandomState randomState,
            ChunkGeneratorStructureState structureState, StructureTemplateManager templates, ResourceManager resources, LevelStorageSource.LevelStorageAccess storage, boolean generateStructures) {
        SeedLevel level = Phantom.allocate(SeedLevel.class);
        level.worldSeed = seed;
        level.access = access;
        level.key = key;
        level.type = type;
        level.templates = templates;
        level.seaLevel = generator.getSeaLevel();
        level.current = new ThreadLocal<>();
        level.sharedRandom = RandomSource.createThreadSafe();
        level.border = new WorldBorder();
        level.data = new Data();
        level.source = SeedChunkSource.create(level, generator, randomState, structureState);
        level.server = SeedServer.create(level, access, templates, resources, storage);
        level.saved = new Saved(storage.getDimensionPath(key).resolve("data").toFile());
        level.structures = new StructureManager(level, new WorldOptions(seed, generateStructures, false), null);
        level.biomeLookup = new BiomeManager((x, y, z) -> level.getUncachedNoiseBiome(x, y, z), BiomeManager.obfuscateSeed(seed));
        level.unlit = new LightChunkGetter() {
            @Override public LightChunk getChunkForLighting(int chunkX, int chunkZ) { return null; }
            @Override public BlockGetter getLevel() { return level; }
        };
        level.light = level.lightUpTo((chunkX, chunkZ) -> Integer.MIN_VALUE);
        Phantom.setFields(level, Level.class, RandomSource.class, level.sharedRandom);
        Phantom.setFields(level, Level.class, RegistryAccess.class, access);
        Phantom.setFields(level, Level.class, BiomeManager.class, level.biomeLookup);
        Phantom.setFields(level, Level.class, WorldBorder.class, level.border);
        Phantom.setFields(level, Level.class, Thread.class, Thread.currentThread());
        BlueprintLevelData.fill(level);
        return level;
    }

    SeedLight lightUpTo(SeedLight.Tops tops) {
        return new SeedLight(this.unlit, tops);
    }

    /** the calling thread decorates {@code region} from now on (null: nothing) */
    void setCurrent(SeedRegion region) {
        if (region == null) this.current.remove();
        else this.current.set(region);
    }

    @Override public long getSeed() { return this.worldSeed; }
    @Override public RegistryAccess registryAccess() { return this.access; }
    @Override public ResourceKey<Level> dimension() { return this.key; }
    @Override public DimensionType dimensionType() { return this.type.value(); }
    @Override public Holder<DimensionType> dimensionTypeRegistration() { return this.type; }
    @Override public ResourceKey<DimensionType> dimensionTypeId() { return this.type.unwrapKey().orElseThrow(); }
    @Override public ServerChunkCache getChunkSource() { return this.source; }
    @Override public MinecraftServer getServer() { return this.server; }
    @Override public ServerLevel getLevel() { return this; }
    @Override public StructureManager structureManager() { return this.structures; }
    @Override public StructureTemplateManager getStructureManager() { return this.templates; }
    @Override public BiomeManager getBiomeManager() { return this.biomeLookup; }
    @Override public LevelLightEngine getLightEngine() { SeedRegion region = this.current.get(); return region == null ? this.light : region.getLightEngine(); }
    @Override public LevelData getLevelData() { return this.data; }
    @Override public GameRules getGameRules() { return this.data.getGameRules(); }
    @Override public Difficulty getDifficulty() { return this.data.getDifficulty(); }
    @Override public WorldBorder getWorldBorder() { return this.border; }
    @Override public RandomSource getRandom() { return this.sharedRandom; }
    @Override public FeatureFlagSet enabledFeatures() { return SeedServer.flags(); }
    @Override public ProfilerFiller getProfiler() { return InactiveProfiler.INSTANCE; }
    @Override public Supplier<ProfilerFiller> getProfilerSupplier() { return () -> InactiveProfiler.INSTANCE; }
    @Override public int getSeaLevel() { return this.seaLevel; }
    @Override public boolean isClientSide() { return false; }
    @Override public boolean isFlat() { return false; }
    @Override public int getSkyDarken() { return 0; }
    @Override public long getGameTime() { return 0L; }
    @Override public long getDayTime() { return 6000L; }
    @Override public boolean isRaining() { return false; }
    @Override public boolean isThundering() { return false; }
    @Override public float getRainLevel(float delta) { return 0.0f; }
    @Override public float getThunderLevel(float delta) { return 0.0f; }
    @Override public List<ServerPlayer> players() { return List.of(); }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, net.minecraft.core.Direction side) { return LazyOptional.empty(); }
    @Override public DimensionDataStorage getDataStorage() { return this.saved; }
    @Override public String toString() { return "SeedGen's world"; }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int quartX, int quartY, int quartZ) {
        return this.source.getGenerator().getBiomeSource().getNoiseBiome(quartX, quartY, quartZ, this.source.randomState().sampler());
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        return this.getUncachedNoiseBiome(quartX, quartY, quartZ);
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) {
        SeedRegion region = this.current.get();
        if (region != null && region.hasChunk(chunkX, chunkZ)) return region.getChunk(chunkX, chunkZ, status, load);
        if (load) throw new IllegalStateException("SeedGen: chunk " + chunkX + "," + chunkZ + " is outside of the region being generated");
        return null;
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        SeedRegion region = this.current.get();
        return region != null && region.hasChunk(chunkX, chunkZ);
    }

    @Override
    public boolean isLoaded(BlockPos pos) {
        return this.hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        SeedRegion region = this.current.get();
        return region != null && this.isLoaded(pos) ? region.getBlockState(pos) : Blocks.AIR.defaultBlockState();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        SeedRegion region = this.current.get();
        return region != null && this.isLoaded(pos) ? region.getFluidState(pos) : Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public int getHeight(Heightmap.Types heightmap, int x, int z) {
        SeedRegion region = this.current.get();
        return region != null && region.hasChunk(x >> 4, z >> 4) ? region.getHeight(heightmap, x, z) : this.getMinBuildHeight();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        SeedRegion region = this.current.get();
        return region != null && region.setBlock(pos, state, flags, recursionLeft);
    }

    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags) { return this.setBlock(pos, state, flags, 512); }
    @Override public boolean removeBlock(BlockPos pos, boolean isMoving) { return this.setBlock(pos, Blocks.AIR.defaultBlockState(), 3, 512); }
    @Override public boolean destroyBlock(BlockPos pos, boolean drop, Entity entity, int recursionLeft) { return this.removeBlock(pos, false); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public boolean addFreshEntity(Entity entity) { return false; }

    // a level tells its players, neighbours, points of interest and listeners about changes: there are none here
    @Override public void onBlockStateChange(BlockPos pos, BlockState before, BlockState after) {}
    @Override public void sendBlockUpdated(BlockPos pos, BlockState before, BlockState after, int flags) {}
    @Override public void updateNeighborsAt(BlockPos pos, Block block) {}
    @Override public void blockUpdated(BlockPos pos, Block block) {}
    @Override public void levelEvent(Player player, int type, BlockPos pos, int data) {}
    @Override public void gameEvent(net.minecraft.world.level.gameevent.GameEvent event, net.minecraft.world.phys.Vec3 position, net.minecraft.world.level.gameevent.GameEvent.Context context) {}
    @Override public void broadcastEntityEvent(Entity entity, byte event) {}
    @Override public boolean shouldTickBlocksAt(long chunkPos) { return false; }
    @Override public boolean isPositionEntityTicking(BlockPos pos) { return false; }
    @Override public boolean isNaturalSpawningAllowed(ChunkPos pos) { return false; }
    @Override public void close() {}

    /** data mods keep per world: in memory only, and asked for by many threads */
    private static final class Saved extends DimensionDataStorage {
        Saved(File folder) { super(folder, DataFixers.getDataFixer()); }
        @Override public synchronized <T extends SavedData> T computeIfAbsent(Function<CompoundTag, T> load, Supplier<T> create, String name) { return super.computeIfAbsent(load, create, name); }
        @Override public synchronized <T extends SavedData> T get(Function<CompoundTag, T> load, String name) { return super.get(load, name); }
        @Override public synchronized void set(String name, SavedData data) { super.set(name, data); }
        @Override public void save() {}
    }

    /** the level data world generation may look at: noon, clear sky, normal difficulty */
    private static final class Data implements LevelData {
        private final GameRules rules = new GameRules();
        @Override public int getXSpawn() { return 0; }
        @Override public int getYSpawn() { return 64; }
        @Override public int getZSpawn() { return 0; }
        @Override public float getSpawnAngle() { return 0.0f; }
        @Override public long getGameTime() { return 0L; }
        @Override public long getDayTime() { return 6000L; }
        @Override public boolean isThundering() { return false; }
        @Override public boolean isRaining() { return false; }
        @Override public void setRaining(boolean raining) {}
        @Override public boolean isHardcore() { return false; }
        @Override public GameRules getGameRules() { return this.rules; }
        @Override public Difficulty getDifficulty() { return Difficulty.NORMAL; }
        @Override public boolean isDifficultyLocked() { return false; }
    }
}
