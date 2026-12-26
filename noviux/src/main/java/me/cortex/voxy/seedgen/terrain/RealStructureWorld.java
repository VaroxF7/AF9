package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.levelgen.RandomSupport;
import novigen.worldgen.NovigenBiomeSource;
import novigen.worldgen.NovigenChunkGenerator;
import novigen.worldgen.StructureTerrainBlender;

/**
 * The structures of a Novigen world exactly as the real chunks make them, built from the seed on the client without a level: the same structure starts (vanilla's own
 * placement, jigsaw assembly and site checks, {@code NovigenChunkGenerator#createStructures} with its village levelling), the same references (every start whose box
 * reaches a chunk, within 8 chunks, plus Novigen's wider reference for villages), the same ground (the structure foundations as {@link StructureTerrainBlender} regions)
 * and the same placement pass: for every chunk, the structures in vanilla's order, each piece placed by its own {@code postProcess} with the random seeded the way
 * {@code ChunkGenerator#applyBiomeDecoration} seeds it, inside the chunk's own box.
 *
 * <p>No second copy of any rule: the starts and pieces are made by the game's code over Novigen's own generator.
 */
public final class RealStructureWorld {
    /** vanilla scans this many chunks around a chunk for the structure starts that reference it ({@code ChunkGenerator#createReferences}) */
    private static final int REFERENCE_RADIUS = 8;
    private static final int MAX_CACHED_CHUNKS = 200_000;

    private final long seed;
    private final NovigenChunkGenerator generator;
    private final RegistryAccess.Frozen access;
    private final ChunkGeneratorStructureState state;
    private final RandomState randomState;
    private final LevelStorageSource.LevelStorageAccess storage;
    private final StructureTemplateManager templates;
    private final StructureManager manager;
    private final Registry<Structure> structureRegistry;
    private final Registry<Biome> biomeRegistry;
    private final LevelHeightAccessor heightAccessor;
    private final int minY;
    private final int height;
    /** the structures by decoration step, in registry order, as ApplyBiomeDecoration walks them (the index in the step seeds the random) */
    private final Map<Integer, List<Structure>> byStep = new TreeMap<>();
    private final List<Holder<StructureSet>> sets;
    /** chunk -> the valid structure starts that begin in it (empty list: none) */
    private final ConcurrentHashMap<Long, List<StructureStart>> starts = new ConcurrentHashMap<>();
    /** chunks the layout scan of a site range has been done for */
    private final ConcurrentHashMap<Long, long[]> siteRanges = new ConcurrentHashMap<>();
    /**
     * Pieces keep state while they are placed (a mineshaft corridor remembers its spider spawner, a failed placement leaves half its flags set). The real game places every
     * piece once, here a chunk can be built more than once, so each build starts from the start as it was laid out: its tag, written before anything was placed.
     */
    private final Map<StructureStart, net.minecraft.nbt.CompoundTag> pristine = Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    private volatile ResourceManager resources;

    private RealStructureWorld(long seed, NovigenChunkGenerator generator, RegistryAccess.Frozen access, RandomState randomState, ChunkGeneratorStructureState state,
            LevelStorageSource.LevelStorageAccess storage, StructureTemplateManager templates, Registry<Biome> biomeRegistry, int minY, int height) {
        this.seed = seed;
        this.generator = generator;
        this.access = access;
        this.state = state;
        this.randomState = randomState;
        this.storage = storage;
        this.templates = templates;
        this.biomeRegistry = biomeRegistry;
        this.structureRegistry = access.registryOrThrow(Registries.STRUCTURE);
        this.minY = minY;
        this.height = height;
        this.heightAccessor = LevelHeightAccessor.create(minY, height);
        // a manager that knows no starts: the starts are made here and handed to the pieces directly
        this.manager = new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, java.util.function.Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(SectionPos pos, Structure structure) {
                return List.of();
            }
        };
        for (Structure structure : this.structureRegistry) {
            this.byStep.computeIfAbsent(structure.step().ordinal(), k -> new ArrayList<>()).add(structure);
        }
        this.sets = new ArrayList<>(state.possibleStructureSets());
    }

    /** The loaded worldgen registries plus the built-in ones (blocks, items, ...) that piece code looks up. */
    private static RegistryAccess.Frozen complete(RegistryAccess loaded) {
        java.util.List<net.minecraft.core.RegistryAccess.RegistryEntry<?>> all = new java.util.ArrayList<>();
        java.util.Set<net.minecraft.resources.ResourceLocation> seen = new java.util.HashSet<>();
        loaded.registries().forEach(e -> {
            if (seen.add(e.key().location())) {
                all.add(e);
            }
        });
        RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).registries().forEach(e -> {
            if (seen.add(e.key().location())) {
                all.add(e);
            }
        });
        return new RegistryAccess.ImmutableRegistryAccess(all.stream().map(e -> (Registry<?>) e.value()).toList()).freeze();
    }

    /**
     * @param resources the data the registries were read from (structure templates are read from it)
     * @return null when the world cannot be set up (the old SeedGen structures are drawn then)
     */
    public static RealStructureWorld create(long seed, NovigenBiomeSource source, RegistryAccess loaded, ResourceManager resources, Holder<NoiseGeneratorSettings> noise,
            boolean deeper, int minY, int height) {
        try {
            if (resources == null || loaded == null) {
                return null;
            }
            RegistryAccess.Frozen access = complete(loaded);
            NovigenChunkGenerator generator = new NovigenChunkGenerator(source, noise, deeper);
            // the game only gives its own noise generator the noise settings of the world; every other generator, Novigen's too, gets these (ChunkMap)
            RandomState random = RandomState.create(NoiseGeneratorSettings.dummy(), access.lookupOrThrow(Registries.NOISE), seed);
            ChunkGeneratorStructureState state = ChunkGeneratorStructureState.createForNormal(random, seed, source, access.lookupOrThrow(Registries.STRUCTURE_SET));
            LevelStorageSource.LevelStorageAccess storage = ScratchFolder.open(seed);
            StructureTemplateManager templates = new StructureTemplateManager(resources, storage, net.minecraft.util.datafix.DataFixers.getDataFixer(), BuiltInRegistries.BLOCK.asLookup());
            RealStructureWorld world = new RealStructureWorld(seed, generator, access, random, state, storage, templates, access.registryOrThrow(Registries.BIOME), generator.getMinY(), generator.getGenDepth());
            world.resources = resources;
            VoxySeedGen.LOGGER.info("Voxy SeedGen builds structures like the real chunks: {} structure sets, {} structures", world.sets.size(), world.structureRegistry.size());
            return world;
        } catch (Throwable t) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not set up the real structure layout, its own structures are drawn: {}", t.toString());
            return null;
        }
    }

    public NovigenChunkGenerator generator() {
        return this.generator;
    }

    public RegistryAccess.Frozen registryAccess() {
        return this.access;
    }

    public RandomState randomState() {
        return this.randomState;
    }

    public ChunkGeneratorStructureState state() {
        return this.state;
    }

    public StructureTemplateManager templates() {
        return this.templates;
    }

    /** an empty save folder for this world, see {@link ScratchFolder} */
    public LevelStorageSource.LevelStorageAccess storage() {
        return this.storage;
    }

    /** a manager that knows no structure starts (they are placed by this class, not by the decoration pass) */
    public StructureManager structureManager() {
        return this.manager;
    }

    public Registry<Biome> biomeRegistry() {
        return this.biomeRegistry;
    }

    public Registry<Structure> structureRegistry() {
        return this.structureRegistry;
    }

    /** the structure starts that begin in this chunk, made by the real generator (valid ones only) */
    public List<StructureStart> startsAt(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        List<StructureStart> known = this.starts.get(key);
        if (known != null) return known;
        if (this.starts.size() >= MAX_CACHED_CHUNKS) {
            this.starts.clear();
            this.pristine.clear();
        }
        // threads that need the same chunk wait for the one that lays it out, the others go on (a big village takes a while)
        return this.starts.computeIfAbsent(key, k -> this.make(chunkX, chunkZ));
    }

    private List<StructureStart> make(int chunkX, int chunkZ) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, this.heightAccessor, this.biomeRegistry, null);
        try {
            this.generator.createStructures(this.access, this.state, this.manager, chunk, this.templates);
        } catch (RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not lay out the structures of chunk {}, {}: {}", chunkX, chunkZ, e.toString());
            return List.of();
        }
        List<StructureStart> valid = null;
        for (StructureStart start : chunk.getAllStarts().values()) {
            if (start != null && start.isValid()) {
                if (valid == null) valid = new ArrayList<>(2);
                valid.add(start);
            }
        }
        if (valid != null) {
            var context = this.pieceContext();
            if (context != null) {
                for (StructureStart start : valid) {
                    try {
                        this.pristine.put(start, start.createTag(context, start.getChunkPos()));
                    } catch (RuntimeException e) {
                        VoxySeedGen.LOGGER.debug("Voxy SeedGen could not keep the first state of a structure start: {}", e.toString());
                    }
                }
            }
        }
        return valid == null ? List.of() : List.copyOf(valid);
    }

    private net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext pieceContext() {
        ResourceManager manager = this.resources;
        return manager == null ? null : new net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext(manager, this.access, this.templates);
    }

    /**
     * The start as it was laid out, before any piece of it was placed: a copy that can be placed without the state an earlier placement left behind. The start itself when
     * no first state was kept.
     */
    public StructureStart fresh(StructureStart start) {
        net.minecraft.nbt.CompoundTag tag = this.pristine.get(start);
        var context = this.pieceContext();
        if (tag == null || context == null) return start;
        try {
            StructureStart copy = StructureStart.loadStaticStart(context, tag.copy(), this.seed);
            return copy != null && copy.isValid() ? copy : start;
        } catch (RuntimeException e) {
            return start;
        }
    }

    /** the chunks, in the given range, in which a structure set puts a site (a structure may or may not start there) */
    private List<ChunkPos> sites(int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        List<ChunkPos> found = new ArrayList<>();
        for (Holder<StructureSet> holder : this.sets) {
            StructurePlacement placement = holder.value().placement();
            if (placement instanceof RandomSpreadStructurePlacement spread) {
                int spacing = Math.max(1, spread.spacing());
                int minRegionX = Math.floorDiv(minChunkX, spacing) - 1;
                int maxRegionX = Math.floorDiv(maxChunkX, spacing) + 1;
                int minRegionZ = Math.floorDiv(minChunkZ, spacing) - 1;
                int maxRegionZ = Math.floorDiv(maxChunkZ, spacing) + 1;
                for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                    for (int rx = minRegionX; rx <= maxRegionX; rx++) {
                        ChunkPos pos = spread.getPotentialStructureChunk(this.seed, rx * spacing, rz * spacing);
                        if (pos.x >= minChunkX && pos.x <= maxChunkX && pos.z >= minChunkZ && pos.z <= maxChunkZ) found.add(pos);
                    }
                }
            } else if (placement instanceof ConcentricRingsStructurePlacement rings) {
                for (ChunkPos pos : this.state.getRingPositionsFor(rings)) {
                    if (pos.x >= minChunkX && pos.x <= maxChunkX && pos.z >= minChunkZ && pos.z <= maxChunkZ) found.add(pos);
                }
            }
        }
        return found;
    }

    /** every valid start that begins within the chunk range (vanilla only looks {@value #REFERENCE_RADIUS} chunks around a chunk for the starts that reference it) */
    public List<StructureStart> startsWithin(int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        List<StructureStart> found = new ArrayList<>();
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        for (ChunkPos site : this.sites(minChunkX, minChunkZ, maxChunkX, maxChunkZ)) {
            if (!seen.add(site.toLong())) continue;
            found.addAll(this.startsAt(site.x, site.z));
        }
        return found;
    }

    /**
     * The starts a chunk references: every start beginning within 8 chunks whose box reaches the chunk (the box of a start with a terrain adjustment is already grown by
     * 12 blocks), and the villages whose box grown by Novigen's wider margin reaches it ({@code NovigenChunkGenerator#createReferences}).
     */
    public List<StructureStart> referencedBy(int chunkX, int chunkZ) {
        return this.referencedBy(chunkX, chunkZ, this.startsWithin(chunkX - REFERENCE_RADIUS, chunkZ - REFERENCE_RADIUS, chunkX + REFERENCE_RADIUS, chunkZ + REFERENCE_RADIUS));
    }

    /** as above from the starts already collected for the whole range around the chunk */
    public List<StructureStart> referencedBy(int chunkX, int chunkZ, List<StructureStart> candidates) {
        if (candidates.isEmpty()) return candidates;
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        List<StructureStart> referenced = null;
        for (StructureStart start : candidates) {
            BoundingBox box = start.getBoundingBox();
            boolean reaches = box.intersects(minX, minZ, minX + 15, minZ + 15);
            if (!reaches && start.getStructure().terrainAdaptation() != net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE
                    && StructureTerrainBlender.isVillage(this.structureRegistry, start.getStructure())
                    && box.inflatedBy(StructureTerrainBlender.VILLAGE_REFERENCE_MARGIN).intersects(minX, minZ, minX + 15, minZ + 15)) {
                reaches = true;
            }
            if (reaches) {
                if (referenced == null) referenced = new ArrayList<>(2);
                referenced.add(start);
            }
        }
        return referenced == null ? List.of() : referenced;
    }

    /** the foundations the chunk's terrain is filled with (the village plateau and skirt, the other footprints) */
    public List<StructureTerrainBlender.FootprintRegion> regions(int chunkX, int chunkZ, List<StructureStart> referenced) {
        if (referenced.isEmpty()) return Collections.emptyList();
        return StructureTerrainBlender.collectRegions(referenced, this.structureRegistry, new ChunkPos(chunkX, chunkZ));
    }

    /** Blocks the structures place, by column: the real placement pass of a tile of chunks. */
    public static final class Blocks {
        private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
        private int count;

        public boolean isEmpty() {
            return this.columns.isEmpty();
        }

        public int count() {
            return this.count;
        }

        /** the structure blocks of the column, or null */
        public Column at(int wx, int wz) {
            return this.columns.get(BlockPos.asLong(wx, 0, wz));
        }

        void put(int wx, int y, int wz, BlockState state) {
            Column column = this.columns.computeIfAbsent(BlockPos.asLong(wx, 0, wz), k -> new Column());
            column.put(y, state);
            this.count++;
        }
    }

    public static final class Column {
        private int[] ys = new int[8];
        private BlockState[] states = new BlockState[8];
        private int n;

        void put(int y, BlockState state) {
            for (int i = 0; i < this.n; i++) {
                if (this.ys[i] == y) {
                    this.states[i] = state;
                    return;
                }
            }
            if (this.n == this.ys.length) {
                this.ys = java.util.Arrays.copyOf(this.ys, this.n * 2);
                this.states = java.util.Arrays.copyOf(this.states, this.n * 2);
            }
            this.ys[this.n] = y;
            this.states[this.n] = state;
            this.n++;
        }

        public int size() {
            return this.n;
        }

        public int y(int i) {
            return this.ys[i];
        }

        public BlockState state(int i) {
            return this.states[i];
        }
    }

    /**
     * The placement pass of one chunk, as {@code ChunkGenerator#applyBiomeDecoration} runs it for structures: the random is seeded from the world seed and the chunk
     * corner, then for every decoration step the structures of that step in registry order (each with its own feature seed from the index in the step), and every start of
     * a structure that the chunk references places its pieces inside the chunk's box.
     *
     * @param referenced the starts the chunk references ({@link #referencedBy})
     * @param terrain    the ground the pieces see (the real surface blocks, structure foundations included)
     */
    public void placeChunk(int chunkX, int chunkZ, List<StructureStart> referenced, TreeGrower.Terrain terrain, Function<BlockPos, Holder<Biome>> biomes, Blocks out) {
        if (referenced.isEmpty()) return;
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        long decorationSeed = random.setDecorationSeed(this.seed, chunkX << 4, chunkZ << 4);
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        BoundingBox writable = new BoundingBox(minX, this.minY + 1, minZ, minX + 15, this.minY + this.height - 1, minZ + 15);
        ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
        List<StructureStart> copies = new ArrayList<>(referenced.size());
        for (StructureStart start : referenced) copies.add(this.fresh(start));
        TreeGrower.Grown grown = TreeGrower.build((level) -> {
            for (Map.Entry<Integer, List<Structure>> step : this.byStep.entrySet()) {
                int index = 0;
                for (Structure structure : step.getValue()) {
                    random.setFeatureSeed(decorationSeed, index, step.getKey());
                    for (StructureStart start : copies) {
                        if (start.getStructure() == structure) {
                            start.placeInChunk(level, this.manager, this.generator, random, writable, chunkPos);
                        }
                    }
                    index++;
                }
            }
        }, terrain, new TreeGrower.World(this.generator, this.minY, this.height, null, this.access), biomes, this.seed, random, "structures of chunk " + chunkX + "," + chunkZ);
        List<BlockPos> positions = grown.positions();
        List<BlockState> states = grown.states();
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            // the pass writes inside the chunk's own box only
            if (pos.getX() >= minX && pos.getX() <= minX + 15 && pos.getZ() >= minZ && pos.getZ() <= minZ + 15) {
                out.put(pos.getX(), pos.getY(), pos.getZ(), states.get(i));
            }
        }
    }
}
