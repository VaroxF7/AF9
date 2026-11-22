package me.cortex.voxy.seedgen.terrain;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.ticks.ProtoChunkTicks;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Generates ephemeral real {@link ProtoChunk} instances up through {@link ChunkStatus#FEATURES}
 * off-thread against a {@link ServerLevel}'s own {@link ChunkGenerator} and registries,
 * without touching disk saves, {@code PoiManager}, {@code StructureCheck}, entity spawns, or server tick queues.
 *
 * <p>Guarantees deadlock-free parallelism across arbitrary terrain/biome/structure/feature mods
 * (Vanilla, Novigen, Tectonic, Biomes O' Plenty, Lithostitched, DynamicTrees, GTCEu, C2ME, etc.) via:
 * <ul>
 *   <li>Strict acyclic stage dependencies computed from {@link ChunkStatus#getDistance} and {@link ChunkStatus#getStatusAroundFullChunk}.</li>
 *   <li>A two-tier bounded cache: lightweight {@link BoundedStartCache} for outer-ring structure starts,
 *       and pin-protected {@link PinnedSlotCache} for full {@link ProtoChunk}s up to {@code FEATURES}.</li>
 *   <li>Sorted-unique stripe locks ({@link SortedStripeLocks}) covering the {@code [-2, +2]} neighborhood
 *       during {@code FEATURES} so concurrent workers never race on overlapping chunk write borders.</li>
 * </ul>
 */
public final class RealChunkPipeline implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Executor DIRECT_EXECUTOR = Runnable::run;
    private static final Set<Heightmap.Types> PRE_FEATURES_HEIGHTMAPS = EnumSet.of(
            Heightmap.Types.OCEAN_FLOOR_WG,
            Heightmap.Types.WORLD_SURFACE_WG
    );
    private static final Set<Heightmap.Types> POST_FEATURES_HEIGHTMAPS = EnumSet.of(
            Heightmap.Types.MOTION_BLOCKING,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            Heightmap.Types.OCEAN_FLOOR,
            Heightmap.Types.WORLD_SURFACE
    );

    private static final ChunkStatus[] STAGE_ORDER = {
            ChunkStatus.STRUCTURE_STARTS,
            ChunkStatus.STRUCTURE_REFERENCES,
            ChunkStatus.BIOMES,
            ChunkStatus.NOISE,
            ChunkStatus.SURFACE,
            ChunkStatus.CARVERS,
            ChunkStatus.FEATURES
    };

    private static final int DEFAULT_START_CACHE_SIZE = 16384;
    private static final int WRITE_LOCK_RADIUS = 2;
    private static final int MAX_RETAINED_POISSON_CHUNKS =
            Math.max(0, Integer.getInteger("noviux.dtPoissonRetainMax", 262_144));

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final Registry<Biome> biomeRegistry;
    private final LevelChunkSection[] sharedEmptySections;
    private final BooleanSupplier cancelled;

    private final SortedStripeLocks stripeLocks = new SortedStripeLocks();
    private final BoundedStartCache<Map<Structure, StructureStart>> startCache =
            new BoundedStartCache<>(DEFAULT_START_CACHE_SIZE);
    private final PinnedSlotCache<ChunkData> slotCache;

    private final ReentrantLock serializedGenLock;
    private final C2meBridge c2meBridge;
    private final DynamicTreesBridge dynamicTreesBridge;
    private final DynamicTreeDeterminism.PoissonRetentionQueue poissonRetention;
    private final boolean generateStructures;

    public RealChunkPipeline(ServerLevel level, int threads, BooleanSupplier cancelled) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
        this.cancelled = cancelled != null ? cancelled : () -> false;

        int sections = level.getSectionsCount();
        this.sharedEmptySections = new LevelChunkSection[sections];
        LevelChunkSection sharedEmpty = new LevelChunkSection(this.biomeRegistry);
        Arrays.fill(this.sharedEmptySections, sharedEmpty);

        // Pre-initialize concentric ring structure state on setup to avoid a vanilla lazy init race.
        ServerChunkCache chunkSource = level.getChunkSource();
        chunkSource.getGeneratorState().ensureStructuresGenerated();

        this.generateStructures = level.getServer().getWorldData().worldGenOptions().generateStructures();
        this.c2meBridge = C2meBridge.detect();
        this.dynamicTreesBridge = DynamicTreesBridge.detect(level);
        if (this.dynamicTreesBridge != null) {
            // Bind BiomeRadiusCoordinator to ServerLevel up front rather than a transient WorldGenRegion.
            this.dynamicTreesBridge.ensureProviderInitialized();
            this.poissonRetention = new DynamicTreeDeterminism.PoissonRetentionQueue(MAX_RETAINED_POISSON_CHUNKS);
        } else {
            this.poissonRetention = null;
        }
        this.serializedGenLock = (this.c2meBridge != null && this.c2meBridge.isSerializedGenerator(this.generator))
                ? new ReentrantLock()
                : null;

        int maxSlots = Math.max(512, Math.min(2048, Math.max(1, threads) * 192));
        this.slotCache = new PinnedSlotCache<>(maxSlots, this::onSlotEvicted);
    }

    /**
     * Ensures chunk {@code (cx, cz)} and all 8 immediate neighbors {@code [cx-1..cx+1, cz-1..cz+1]}
     * have completed {@link ChunkStatus#FEATURES}, pins all 9 slots so none can be evicted, and
     * returns a {@link PinnedGrid} providing thread-safe snapshot block extraction and {@code AutoCloseable} unpinning.
     */
    public PinnedGrid ensureChunkReady(int cx, int cz) {
        checkCancelled();

        @SuppressWarnings("unchecked")
        PinnedSlotCache.Slot<ChunkData>[] gridSlots = new PinnedSlotCache.Slot[9];
        boolean success = false;
        try {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = cx + dx;
                    int nz = cz + dz;
                    gridSlots[(dz + 1) * 3 + (dx + 1)] =
                            slotCache.getOrCreatePinned(nx, nz, () -> new ChunkData(nx, nz));
                }
            }

            // Advance center first, then all 8 neighbors so cross-border FEATURES writes into center complete.
            advanceSlot(gridSlots[4], ChunkStatus.FEATURES);
            for (int i = 0; i < 9; i++) {
                if (i != 4) {
                    advanceSlot(gridSlots[i], ChunkStatus.FEATURES);
                }
            }
            success = true;
            return new PinnedGrid(this, cx, cz, gridSlots);
        } finally {
            if (!success) {
                unpinArray(gridSlots);
            }
        }
    }

    private void checkCancelled() {
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException("SeedGen real chunk pipeline cancelled");
        }
    }

    private void advanceSlot(PinnedSlotCache.Slot<ChunkData> slot, ChunkStatus target) {
        ChunkData data = slot.payload();
        if (data.status.isOrAfter(target)) {
            return;
        }

        for (ChunkStatus stage : STAGE_ORDER) {
            if (target.getIndex() < stage.getIndex()) {
                break;
            }
            if (data.status.isOrAfter(stage)) {
                continue;
            }
            checkCancelled();
            runStageForSlot(slot, data, stage);
        }
    }

    private void runStageForSlot(PinnedSlotCache.Slot<ChunkData> slot, ChunkData data, ChunkStatus stage) {
        if (stage == ChunkStatus.STRUCTURE_STARTS) {
            runStructureStarts(data);
            return;
        }

        int range = stage.getRange();
        List<ChunkAccess> regionChunks;
        List<PinnedSlotCache.Slot<ChunkData>> depPins;

        if (range <= 0) {
            ensureSlotChunkAllocated(data);
            regionChunks = List.of(data.chunk);
            depPins = Collections.emptyList();
        } else {
            int diameter = 2 * range + 1;
            regionChunks = new ArrayList<>(diameter * diameter);
            depPins = new ArrayList<>(25);
            try {
                for (int dz = -range; dz <= range; dz++) {
                    for (int dx = -range; dx <= range; dx++) {
                        int nx = data.cx + dx;
                        int nz = data.cz + dz;
                        if (dx == 0 && dz == 0) {
                            ensureSlotChunkAllocated(data);
                            regionChunks.add(data.chunk);
                        } else {
                            int dist = Math.max(Math.abs(dx), Math.abs(dz));
                            ChunkStatus reqStatus = dependencyStatus(stage, dist);
                            ChunkAccess depChunk = resolveDependency(nx, nz, reqStatus, depPins);
                            regionChunks.add(depChunk);
                        }
                    }
                }
            } catch (Throwable t) {
                unpinList(depPins);
                throw t;
            }
        }

        try {
            if (stage == ChunkStatus.FEATURES) {
                if (serializedGenLock != null) {
                    serializedGenLock.lock();
                }
                try {
                    stripeLocks.withBoxLock(data.cx, data.cz, WRITE_LOCK_RADIUS, () ->
                            executeStageLocked(data, stage, regionChunks));
                } finally {
                    if (serializedGenLock != null) {
                        serializedGenLock.unlock();
                    }
                }
            } else {
                if (serializedGenLock != null) {
                    serializedGenLock.lock();
                }
                try {
                    stripeLocks.withSingleLock(data.cx, data.cz, () ->
                            executeStageLocked(data, stage, regionChunks));
                } finally {
                    if (serializedGenLock != null) {
                        serializedGenLock.unlock();
                    }
                }
            }
        } finally {
            unpinList(depPins);
        }
    }

    private void runStructureStarts(ChunkData data) {
        synchronized (data.monitor) {
            if (data.status.isOrAfter(ChunkStatus.STRUCTURE_STARTS)) {
                return;
            }
            ensureSlotChunkAllocated(data);
            long key = ChunkPos.asLong(data.cx, data.cz);
            Map<Structure, StructureStart> cached = startCache.get(key);
            if (cached != null) {
                if (!cached.isEmpty()) {
                    data.chunk.setAllStarts(new HashMap<>(cached));
                }
                data.chunk.setStatus(ChunkStatus.STRUCTURE_STARTS);
                data.status = ChunkStatus.STRUCTURE_STARTS;
                return;
            }

            computeStructureStarts(data.chunk);
            Map<Structure, StructureStart> rawStarts = data.chunk.getAllStarts();
            startCache.put(key, rawStarts.isEmpty()
                    ? Collections.emptyMap()
                    : Collections.unmodifiableMap(new HashMap<>(rawStarts)));
            data.chunk.setStatus(ChunkStatus.STRUCTURE_STARTS);
            data.status = ChunkStatus.STRUCTURE_STARTS;
        }
    }

    private void executeStageLocked(ChunkData data, ChunkStatus stage, List<ChunkAccess> regionChunks) {
        synchronized (data.monitor) {
            if (data.status.isOrAfter(stage)) {
                return;
            }
            ProtoChunk chunk = data.chunk;
            ServerChunkCache chunkSource = level.getChunkSource();
            RandomState randomState = chunkSource.randomState();
            StructureManager levelStructures = level.structureManager();

            if (stage == ChunkStatus.STRUCTURE_REFERENCES) {
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, -1);
                withC2meRegion(region, () ->
                        generator.createReferences(region, levelStructures.forWorldGenRegion(region), chunk));
            } else if (stage == ChunkStatus.BIOMES) {
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, -1);
                withC2meRegion(region, () ->
                        generator.createBiomes(
                                DIRECT_EXECUTOR,
                                randomState,
                                Blender.of(region),
                                levelStructures.forWorldGenRegion(region),
                                chunk
                        ).join());
            } else if (stage == ChunkStatus.NOISE) {
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, 0);
                withC2meRegion(region, () -> {
                    generator.fillFromNoise(
                            DIRECT_EXECUTOR,
                            Blender.of(region),
                            randomState,
                            levelStructures.forWorldGenRegion(region),
                            chunk
                    ).join();
                    Heightmap.primeHeightmaps(chunk, PRE_FEATURES_HEIGHTMAPS);
                });
            } else if (stage == ChunkStatus.SURFACE) {
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, 0);
                withC2meRegion(region, () ->
                        generator.buildSurface(region, levelStructures.forWorldGenRegion(region), randomState, chunk));
            } else if (stage == ChunkStatus.CARVERS) {
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, 0);
                withC2meRegion(region, () -> {
                    Blender.addAroundOldChunksCarvingMaskFilter(region, chunk);
                    generator.applyCarvers(
                            region,
                            level.getSeed(),
                            randomState,
                            level.getBiomeManager(),
                            levelStructures.forWorldGenRegion(region),
                            chunk,
                            GenerationStep.Carving.AIR
                    );
                });
            } else if (stage == ChunkStatus.FEATURES) {
                Heightmap.primeHeightmaps(chunk, POST_FEATURES_HEIGHTMAPS);
                EphemeralWorldGenRegion region = new EphemeralWorldGenRegion(level, regionChunks, stage, 1);
                withC2meRegion(region, () -> {
                    generator.applyBiomeDecoration(region, chunk, levelStructures.forWorldGenRegion(region));
                    Blender.generateBorderTicks(region, chunk);
                });
            }

            chunk.setStatus(stage);
            data.status = stage;
        }
    }

    private ChunkAccess resolveDependency(
            int nx, int nz,
            ChunkStatus reqStatus,
            List<PinnedSlotCache.Slot<ChunkData>> depPins) {
        if (!reqStatus.isOrAfter(ChunkStatus.STRUCTURE_REFERENCES)) {
            long key = packChunkKey(nx, nz);
            Map<Structure, StructureStart> starts = startCache.get(key);
            if (starts == null) {
                PinnedSlotCache.Slot<ChunkData> existing = slotCache.getPinnedIfPresent(nx, nz);
                if (existing != null) {
                    try {
                        advanceSlot(existing, ChunkStatus.STRUCTURE_STARTS);
                        starts = startCache.get(key);
                        if (starts == null) {
                            Map<Structure, StructureStart> raw = existing.payload().chunk.getAllStarts();
                            starts = raw.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(new HashMap<>(raw));
                            startCache.put(key, starts);
                        }
                    } finally {
                        slotCache.unpin(existing);
                    }
                } else {
                    starts = computeStandaloneStarts(nx, nz);
                    startCache.put(key, starts);
                }
            }
            return new StartOnlyProtoChunk(new ChunkPos(nx, nz), sharedEmptySections, level, biomeRegistry, starts);
        }

        PinnedSlotCache.Slot<ChunkData> depSlot = slotCache.getOrCreatePinned(nx, nz, () -> new ChunkData(nx, nz));
        depPins.add(depSlot);
        advanceSlot(depSlot, reqStatus);
        return depSlot.payload().chunk;
    }

    private static long packChunkKey(int cx, int cz) {
        return ((long) cx & 0xFFFFFFFFL) | (((long) cz & 0xFFFFFFFFL) << 32);
    }

    private Map<Structure, StructureStart> computeStandaloneStarts(int cx, int cz) {
        if (!generateStructures) {
            return Collections.emptyMap();
        }
        ProtoChunk scratch = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, level, biomeRegistry, null);
        computeStructureStarts(scratch);
        Map<Structure, StructureStart> raw = scratch.getAllStarts();
        return raw.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(new HashMap<>(raw));
    }

    private void computeStructureStarts(ProtoChunk chunk) {
        if (!generateStructures) {
            return;
        }
        StructureTemplateManager templateManager = level.getStructureManager();
        if (serializedGenLock != null) {
            serializedGenLock.lock();
        }
        try {
            generator.createStructures(
                    level.registryAccess(),
                    level.getChunkSource().getGeneratorState(),
                    level.structureManager(),
                    chunk,
                    templateManager
            );
        } finally {
            if (serializedGenLock != null) {
                serializedGenLock.unlock();
            }
        }
    }

    private void ensureSlotChunkAllocated(ChunkData data) {
        if (data.chunk == null) {
            synchronized (data.monitor) {
                if (data.chunk == null) {
                    data.chunk = new ProtoChunk(
                            new ChunkPos(data.cx, data.cz),
                            UpgradeData.EMPTY,
                            level,
                            biomeRegistry,
                            null
                    );
                }
            }
        }
    }

    private void withC2meRegion(WorldGenRegion region, Runnable action) {
        if (c2meBridge != null) {
            c2meBridge.setCurrentRegion(region);
            try {
                action.run();
            } finally {
                c2meBridge.clearCurrentRegion();
            }
        } else {
            action.run();
        }
    }

    private void unpinList(List<PinnedSlotCache.Slot<ChunkData>> pins) {
        for (int i = 0; i < pins.size(); i++) {
            slotCache.unpin(pins.get(i));
        }
    }

    private void unpinArray(PinnedSlotCache.Slot<ChunkData>[] pins) {
        for (PinnedSlotCache.Slot<ChunkData> pin : pins) {
            if (pin != null) {
                slotCache.unpin(pin);
            }
        }
    }

    private void onSlotEvicted(PinnedSlotCache.Slot<ChunkData> slot) {
        // Retain DynamicTrees' 16-byte PoissonDiscChunkSet across slot evictions (up to MAX_RETAINED_POISSON_CHUNKS,
        // ~12 MB for 262K chunks) so real server chunks generated later in the session reuse the exact same (x, z)
        // tree positions that SeedGen wrote into the LODs instead of regenerating shifted Poisson discs.
        if (dynamicTreesBridge != null && poissonRetention != null) {
            ChunkData d = slot.payload();
            if (!level.getChunkSource().hasChunk(d.cx, d.cz)) {
                poissonRetention.retain(d.cx, d.cz, (oldCx, oldCz) -> {
                    if (!level.getChunkSource().hasChunk(oldCx, oldCz)) {
                        dynamicTreesBridge.unloadChunk(oldCx, oldCz);
                    }
                });
            }
        }
    }

    @Override
    public void close() {
        // Intentionally leave retained DynamicTrees Poisson discs in LevelPoissonDiscProvider while the world stays
        // open so chunks visited after SeedGen finishes still match their LODs; DynamicTrees' WorldGenEventHandler
        // clears the entire providerMap automatically on LevelEvent.Unload.
        slotCache.clearAll();
        if (poissonRetention != null) {
            poissonRetention.clear();
        }
        startCache.clear();
    }

    /**
     * Exact port of {@code ChunkMap.getDependencyStatus(ChunkStatus, int)}:
     * distance 0 requires {@code target.getParent()}, whereas {@code distance > 0} follows
     * {@link ChunkStatus#getStatusAroundFullChunk(int)}.
     */
    public static ChunkStatus dependencyStatus(ChunkStatus target, int chebyshevDist) {
        if (chebyshevDist <= 0) {
            return target.getParent();
        }
        return ChunkStatus.getStatusAroundFullChunk(ChunkStatus.getDistance(target) + chebyshevDist);
    }

    // -------------------------------------------------------------------------
    // Ephemeral WorldGenRegion & StartOnlyProtoChunk
    // -------------------------------------------------------------------------

    /**
     * WorldGenRegion that performs all chunk writes locally in memory while suppressing
     * {@code ServerLevel.onBlockStateChange} (avoids flooding main-thread POI updates & disk POIs)
     * and entity spawning (avoids entity leaks & off-thread Forge spawn events).
     */
    private static final class EphemeralWorldGenRegion extends WorldGenRegion {
        EphemeralWorldGenRegion(
                ServerLevel level,
                List<ChunkAccess> cache,
                ChunkStatus generatingStatus,
                int writeRadiusCutoff) {
            super(level, cache, generatingStatus, writeRadiusCutoff);
        }

        @Override
        public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
            if (!ensureCanWrite(pos)) {
                return false;
            }
            ChunkAccess chunk = getChunk(pos);
            BlockState prev = chunk.setBlockState(pos, state, false);
            if (state.hasBlockEntity()) {
                if (chunk.getStatus().getChunkType() == ChunkStatus.ChunkType.LEVELCHUNK) {
                    BlockEntity be = ((EntityBlock) state.getBlock()).newBlockEntity(pos, state);
                    if (be != null) {
                        chunk.setBlockEntity(be);
                    } else {
                        chunk.removeBlockEntity(pos);
                    }
                } else {
                    CompoundTag tag = new CompoundTag();
                    tag.putInt("x", pos.getX());
                    tag.putInt("y", pos.getY());
                    tag.putInt("z", pos.getZ());
                    tag.putString("id", "DUMMY");
                    chunk.setBlockEntityNbt(tag);
                }
            } else if (prev != null && prev.hasBlockEntity()) {
                chunk.removeBlockEntity(pos);
            }
            if (state.hasPostProcess(this, pos)) {
                chunk.markPosForPostprocessing(pos);
            }
            return true;
        }

        @Override
        public boolean addFreshEntity(Entity entity) {
            return true;
        }
    }

    private static final class StartOnlyProtoChunk extends ProtoChunk {
        private final Map<Structure, StructureStart> starts;

        StartOnlyProtoChunk(
                ChunkPos pos,
                LevelChunkSection[] sharedEmptySections,
                LevelHeightAccessor heightAccessor,
                Registry<Biome> biomeRegistry,
                Map<Structure, StructureStart> starts) {
            super(
                    pos,
                    UpgradeData.EMPTY,
                    sharedEmptySections,
                    new ProtoChunkTicks<>(),
                    new ProtoChunkTicks<>(),
                    heightAccessor,
                    biomeRegistry,
                    null
            );
            this.starts = starts;
        }

        @Override
        public ChunkStatus getStatus() {
            return ChunkStatus.STRUCTURE_STARTS;
        }

        @Override
        public StructureStart getStartForStructure(Structure structure) {
            return starts.get(structure);
        }

        @Override
        public Map<Structure, StructureStart> getAllStarts() {
            return starts;
        }

        @Override
        public void setStartForStructure(Structure structure, StructureStart start) {
            throw new UnsupportedOperationException("StartOnlyProtoChunk is read-only");
        }

        @Override
        public void setAllStarts(Map<Structure, StructureStart> starts) {
            throw new UnsupportedOperationException("StartOnlyProtoChunk is read-only");
        }
    }

    // -------------------------------------------------------------------------
    // Pinned Grid Handle returned to callers
    // -------------------------------------------------------------------------

    /**
     * Pinned 3x3 chunk neighborhood whose center chunk {@code grid[4]} and all 8 neighbors
     * have completed {@link ChunkStatus#FEATURES}. Must be closed after voxelization & lighting.
     */
    public static final class PinnedGrid implements AutoCloseable {
        private final RealChunkPipeline pipeline;
        private final int centerCx;
        private final int centerCz;
        private final PinnedSlotCache.Slot<ChunkData>[] slots;
        private final ChunkAccess[] chunks = new ChunkAccess[9];
        private boolean closed;

        PinnedGrid(
                RealChunkPipeline pipeline,
                int centerCx,
                int centerCz,
                PinnedSlotCache.Slot<ChunkData>[] slots) {
            this.pipeline = pipeline;
            this.centerCx = centerCx;
            this.centerCz = centerCz;
            this.slots = slots;
            for (int i = 0; i < 9; i++) {
                this.chunks[i] = slots[i].payload().chunk;
            }
        }

        public ChunkAccess centerChunk() {
            return chunks[4];
        }

        public ChunkAccess[] grid3x3() {
            return chunks;
        }

        /**
         * Computes lighting under the {@code [-1, +1]} stripe lock briefly around voxel extraction
         * so no overlapping neighbor {@code FEATURES} stage mutates edge sections concurrently.
         */
        public RealChunkLighting.SectionRange computeRangeAndLight(
                int minSection,
                int maxSectionExclusive,
                boolean hasSkyLight,
                RealChunkLighting.LightVolume[] outVolume) {
            RealChunkLighting.SectionRange[] rangeRef = new RealChunkLighting.SectionRange[1];
            pipeline.stripeLocks.withBoxLock(centerCx, centerCz, 1, () -> {
                RealChunkLighting.SectionRange range = RealChunkLighting.computeSectionRange(
                        chunks, minSection, maxSectionExclusive);
                rangeRef[0] = range;
                outVolume[0] = RealChunkLighting.extractGrid(chunks, range);
            });
            // Light propagation only touches the private thread-local volume, so it runs outside the lock.
            outVolume[0].compute(hasSkyLight);
            return rangeRef[0];
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                pipeline.unpinArray(slots);
            }
        }
    }

    private static final class ChunkData {
        final int cx;
        final int cz;
        final Object monitor = new Object();
        volatile ChunkStatus status = ChunkStatus.EMPTY;
        volatile ProtoChunk chunk;

        ChunkData(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }
    }

    // -------------------------------------------------------------------------
    // Pure-Java Concurrency & Cache Primitives (unit tested directly)
    // -------------------------------------------------------------------------

    /**
     * Deadlock-free 2D striped locking over a {@code (2*r+1)x(2*r+1)} chunk box.
     * Collects, sorts, and deduplicates stripe indices in strictly ascending order before locking.
     */
    public static final class SortedStripeLocks {
        // One stripe per chunk inside any 512x512 chunk window: chunks that are close together never share a
        // stripe, so workers on neighbouring tiles no longer wait on each other through hash collisions
        // (with 4096 hashed stripes a 25-chunk box collided with another worker's box ~15% of the time).
        public static final int STRIPE_COUNT = 512 * 512;
        private static final int STRIPE_MASK = 511;

        private final java.util.concurrent.atomic.AtomicReferenceArray<ReentrantLock> stripes =
                new java.util.concurrent.atomic.AtomicReferenceArray<>(STRIPE_COUNT);
        private final ThreadLocal<int[]> scratchIndices = ThreadLocal.withInitial(() -> new int[121]);

        public SortedStripeLocks() {
        }

        private ReentrantLock stripe(int index) {
            ReentrantLock lock = stripes.get(index);
            if (lock == null) {
                stripes.compareAndSet(index, null, new ReentrantLock());
                lock = stripes.get(index);
            }
            return lock;
        }

        public static int stripeIndex(int cx, int cz) {
            return ((cz & STRIPE_MASK) << 9) | (cx & STRIPE_MASK);
        }

        public void withSingleLock(int cx, int cz, Runnable action) {
            ReentrantLock lock = stripe(stripeIndex(cx, cz));
            lock.lock();
            try {
                action.run();
            } finally {
                lock.unlock();
            }
        }

        public void withBoxLock(int cx, int cz, int radius, Runnable action) {
            int side = 2 * radius + 1;
            int rawCount = side * side;
            int[] buf = scratchIndices.get();
            if (buf.length < rawCount) {
                buf = new int[rawCount];
                scratchIndices.set(buf);
            }

            int pos = 0;
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    buf[pos++] = stripeIndex(cx + dx, cz + dz);
                }
            }

            Arrays.sort(buf, 0, rawCount);
            int unique = 0;
            int prev = -1;
            for (int i = 0; i < rawCount; i++) {
                int s = buf[i];
                if (s != prev) {
                    buf[unique++] = s;
                    prev = s;
                }
            }

            for (int i = 0; i < unique; i++) {
                stripe(buf[i]).lock();
            }
            try {
                action.run();
            } finally {
                for (int i = unique - 1; i >= 0; i--) {
                    stripe(buf[i]).unlock();
                }
            }
        }
    }

    /**
     * Thread-safe bounded LRU cache keyed by packed {@code ChunkPos} {@code long}.
     */
    public static final class BoundedStartCache<V> {
        private final int maxEntries;
        private final Map<Long, V> map;

        public BoundedStartCache(int maxEntries) {
            this.maxEntries = Math.max(16, maxEntries);
            this.map = new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, V> eldest) {
                    return size() > BoundedStartCache.this.maxEntries;
                }
            };
        }

        public synchronized V get(long key) {
            return map.get(key);
        }

        public synchronized void put(long key, V value) {
            map.put(key, value);
        }

        public synchronized int size() {
            return map.size();
        }

        public synchronized void clear() {
            map.clear();
        }
    }

    /**
     * Pin-protected bounded LRU cache. Eviction only removes unpinned ({@code pinCount == 0})
     * eldest entries, and executes {@code onEvict} outside the cache lock.
     */
    public static final class PinnedSlotCache<T> {
        public interface Supplier<T> {
            T create();
        }

        public static final class Slot<T> {
            final long key;
            final AtomicInteger pinCount = new AtomicInteger(0);
            private final T payload;

            Slot(long key, T payload) {
                this.key = key;
                this.payload = payload;
            }

            public T payload() {
                return payload;
            }

            public int pinCount() {
                return pinCount.get();
            }
        }

        private final int maxSlots;
        private final Consumer<Slot<T>> onEvict;
        private final Object lock = new Object();
        private final LinkedHashMap<Long, Slot<T>> map = new LinkedHashMap<>(256, 0.75f, true);

        public PinnedSlotCache(int maxSlots, Consumer<Slot<T>> onEvict) {
            this.maxSlots = Math.max(16, maxSlots);
            this.onEvict = onEvict != null ? onEvict : s -> {};
        }

        private static long slotKey(int cx, int cz) {
            return ((long) cx & 0xFFFFFFFFL) | (((long) cz & 0xFFFFFFFFL) << 32);
        }

        public Slot<T> getPinnedIfPresent(int cx, int cz) {
            long key = slotKey(cx, cz);
            synchronized (lock) {
                Slot<T> slot = map.get(key);
                if (slot != null) {
                    slot.pinCount.incrementAndGet();
                }
                return slot;
            }
        }

        public Slot<T> getOrCreatePinned(int cx, int cz, Supplier<T> factory) {
            long key = slotKey(cx, cz);
            Slot<T> slot;
            List<Slot<T>> evicted = null;
            synchronized (lock) {
                slot = map.get(key);
                if (slot == null) {
                    slot = new Slot<>(key, factory.create());
                    map.put(key, slot);
                }
                slot.pinCount.incrementAndGet();
                if (map.size() > maxSlots) {
                    evicted = collectEvictableLocked();
                }
            }
            notifyEvicted(evicted);
            return slot;
        }

        public void unpin(Slot<T> slot) {
            int remaining = slot.pinCount.decrementAndGet();
            if (remaining <= 0) {
                List<Slot<T>> evicted = null;
                synchronized (lock) {
                    if (map.size() > maxSlots) {
                        evicted = collectEvictableLocked();
                    }
                }
                notifyEvicted(evicted);
            }
        }

        public int size() {
            synchronized (lock) {
                return map.size();
            }
        }

        public List<Slot<T>> clearAll() {
            List<Slot<T>> removed;
            synchronized (lock) {
                removed = new ArrayList<>(map.values());
                map.clear();
            }
            return removed;
        }

        private List<Slot<T>> collectEvictableLocked() {
            List<Slot<T>> evicted = null;
            Iterator<Slot<T>> it = map.values().iterator();
            while (map.size() > maxSlots && it.hasNext()) {
                Slot<T> candidate = it.next();
                if (candidate.pinCount.get() == 0) {
                    it.remove();
                    if (evicted == null) {
                        evicted = new ArrayList<>(4);
                    }
                    evicted.add(candidate);
                }
            }
            return evicted;
        }

        private void notifyEvicted(List<Slot<T>> evicted) {
            if (evicted != null) {
                for (int i = 0; i < evicted.size(); i++) {
                    onEvict.accept(evicted.get(i));
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Optional Mod Interop Bridges (C2ME & DynamicTrees)
    // -------------------------------------------------------------------------

    private static final class C2meBridge {
        private final Method setCurrentRegion;
        private final Method clearCurrentRegion;
        private final Method isSerializedGenerator;

        private C2meBridge(Method setCurrentRegion, Method clearCurrentRegion, Method isSerializedGenerator) {
            this.setCurrentRegion = setCurrentRegion;
            this.clearCurrentRegion = clearCurrentRegion;
            this.isSerializedGenerator = isSerializedGenerator;
        }

        static C2meBridge detect() {
            try {
                Class<?> stateCls = Class.forName("com.ishland.c2me.opts.chunk_access.common.CurrentWorldGenState");
                Method setM = stateCls.getMethod("setCurrentRegion", WorldGenRegion.class);
                Method clearM = stateCls.getMethod("clearCurrentRegion");

                Method serializedM = null;
                try {
                    Class<?> statusUtilsCls = Class.forName("com.ishland.c2me.threading.worldgen.common.ChunkStatusUtils");
                    serializedM = statusUtilsCls.getMethod("isSerializedGenerator", ChunkGenerator.class);
                } catch (Throwable ignored) {
                }
                return new C2meBridge(setM, clearM, serializedM);
            } catch (Throwable ignored) {
                return null;
            }
        }

        void setCurrentRegion(WorldGenRegion region) {
            try {
                setCurrentRegion.invoke(null, region);
            } catch (Throwable t) {
                LOGGER.debug("C2ME setCurrentRegion failed", t);
            }
        }

        void clearCurrentRegion() {
            try {
                clearCurrentRegion.invoke(null);
            } catch (Throwable t) {
                LOGGER.debug("C2ME clearCurrentRegion failed", t);
            }
        }

        boolean isSerializedGenerator(ChunkGenerator gen) {
            if (isSerializedGenerator == null) return false;
            try {
                return Boolean.TRUE.equals(isSerializedGenerator.invoke(null, gen));
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    private static final class DynamicTreesBridge {
        private final Object discProvider;
        private final Object levelContext;
        private final Method getProvider;
        private final Method unloadChunkPoissonData;

        private DynamicTreesBridge(
                Object discProvider,
                Object levelContext,
                Method getProvider,
                Method unloadChunkPoissonData) {
            this.discProvider = discProvider;
            this.levelContext = levelContext;
            this.getProvider = getProvider;
            this.unloadChunkPoissonData = unloadChunkPoissonData;
        }

        static DynamicTreesBridge detect(ServerLevel level) {
            try {
                Class<?> featCls = Class.forName("com.ferreusveritas.dynamictrees.worldgen.DynamicTreeFeature");
                Field providerField = featCls.getField("DISC_PROVIDER");
                Object discProvider = providerField.get(null);
                if (discProvider == null) return null;

                Class<?> ctxCls = Class.forName("com.ferreusveritas.dynamictrees.util.LevelContext");
                Method createCtx = ctxCls.getMethod("create", LevelAccessor.class);
                Object ctx = createCtx.invoke(null, level);
                if (ctx == null) return null;

                Class<?> universalCls = discProvider.getClass();
                Method getProvider = universalCls.getMethod("getProvider", ctxCls);
                Method unload = universalCls.getMethod("unloadChunkPoissonData", ctxCls, ChunkPos.class);
                return new DynamicTreesBridge(discProvider, ctx, getProvider, unload);
            } catch (Throwable ignored) {
                return null;
            }
        }

        void ensureProviderInitialized() {
            try {
                getProvider.invoke(discProvider, levelContext);
            } catch (Throwable ignored) {
            }
        }

        void unloadChunk(int cx, int cz) {
            try {
                Object provider = getProvider.invoke(discProvider, levelContext);
                if (provider != null) {
                    synchronized (provider) {
                        unloadChunkPoissonData.invoke(discProvider, levelContext, new ChunkPos(cx, cz));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
