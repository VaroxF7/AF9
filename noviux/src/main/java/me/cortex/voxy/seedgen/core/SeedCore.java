package me.cortex.voxy.seedgen.core;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import java.util.zip.CRC32;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.gpu.GroundAhead;
import me.cortex.voxy.seedgen.terrain.RealStructureWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import novigen.config.NovigenConfig;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import novigen.worldgen.NovigenBiomeSource;
import novigen.worldgen.NovigenChunkGenerator;
import novigen.worldgen.NovigenColumns;
import novigen.worldgen.NovigenRockLayers;
import novigen.worldgen.NovigenTreeSeeding;
import novigen.worldgen.StructureTerrainBlender;

/**
 * Builds the chunks of a Novigen world from its seed, without a server: the blocks a real chunk has when it is generated, down to the last fern.
 *
 * <p>Three stages, each a pure function of the seed and the chunk position, so any number of threads can work on any chunks in any order and always get the same:
 * <ol>
 * <li>{@link SeedGround}: terrain, surface, water, structure plateaus, height maps, from the same column code the real generator runs;</li>
 * <li>{@link SeedDelta}: the generator's own decoration of the chunk (structures, every biome feature of the game and of mods, Novigen's plants and trees), run by the
 * game's code in a {@link SeedRegion} over the bare ground of the chunk and its neighbours, kept as the list of blocks it changed;</li>
 * <li>the finished chunk: the ground, the changes of the nine decorations that reach it, and the rock layers, which come last in a real chunk too.</li>
 * </ol>
 */
public final class SeedCore {
    /** counted up when this code builds something else than before */
    private static final int VERSION = 2;
    private final RealStructureWorld structures;
    private final NovigenChunkGenerator generator;
    private final NovigenBiomeSource biomes;
    private final Registry<Biome> biomeRegistry;
    private final SeedLevel level;
    private final LevelHeightAccessor height;
    private final int minY;
    private final int worldHeight;
    private final int seaLevel;
    private final SeedSection[] emptySections;
    private final SeedStore<SeedGround> grounds;
    private final SeedStore<SeedDelta> deltas;
    private final SeedStore<SeedChunk> chunks;
    private final ThreadLocal<BlockState[][]> columnScratch;
    /** nanoseconds spent in the three stages, over all threads */
    public final LongAdder groundNanos = new LongAdder(), decorationNanos = new LongAdder(), mergeNanos = new LongAdder();

    private SeedCore(RealStructureWorld structures, SeedLevel level, long memory) {
        this.structures = structures;
        this.generator = structures.generator();
        this.biomes = this.generator.getNovigenBiomeSource();
        this.biomeRegistry = structures.biomeRegistry();
        this.level = level;
        this.minY = this.generator.getMinY();
        this.worldHeight = this.generator.getGenDepth();
        this.seaLevel = this.generator.getSeaLevel();
        this.height = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        this.emptySections = SeedGround.emptySections(this.height.getSectionsCount(), this.biomeContainer(null));
        this.columnScratch = ThreadLocal.withInitial(() -> new BlockState[256][this.worldHeight]);
        this.grounds = new SeedStore<>(memory * 2 / 5, SeedGround::weight, key -> this.makeGround(ChunkPos.getX(key), ChunkPos.getZ(key)));
        this.deltas = new SeedStore<>(memory / 5, SeedDelta::weight, key -> this.makeDelta(ChunkPos.getX(key), ChunkPos.getZ(key)));
        this.chunks = new SeedStore<>(memory * 2 / 5, chunk -> 14000, key -> this.makeChunk(ChunkPos.getX(key), ChunkPos.getZ(key)));
    }

    /**
     * @param dimensionType the type of the world's dimension (its height decides how many sections a chunk has)
     * @param memory        about how many bytes of finished chunks may be kept for their neighbours
     */
    public static SeedCore create(RealStructureWorld structures, long seed, ResourceKey<Level> dimension, ResourceKey<DimensionType> dimensionType, ResourceManager resources, boolean generateStructures, long memory) {
        NovigenChunkGenerator generator = structures.generator();
        Registry<DimensionType> types = structures.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE);
        Holder<DimensionType> type = types.getHolderOrThrow(dimensionType);
        if (type.value().minY() != generator.getMinY() || type.value().height() != generator.getGenDepth()) {
            throw new IllegalStateException("the dimension type " + dimensionType.location() + " (y " + type.value().minY() + ", height " + type.value().height() + ") does not fit the generator (y "
                    + generator.getMinY() + ", height " + generator.getGenDepth() + ")");
        }
        generator.getNovigenBiomeSource().initForSeed(seed);
        structures.state().ensureStructuresGenerated();
        NovigenTreeSeeding.install();
        NovigenTreeSeeding.warmUp(generator.getNovigenBiomeSource(), dimension.location());
        SeedLevel level = SeedLevel.create(seed, structures.registryAccess(), dimension, type, generator, structures.randomState(), structures.state(), structures.templates(), resources, structures.storage(), generateStructures);
        SeedCore core = new SeedCore(structures, level, memory);
        VoxySeedGen.LOGGER.info("Voxy SeedGen builds far chunks with the generator of the world itself ({} from seed {}, {} MB for neighbouring chunks)", dimension.location(), seed, memory >> 20);
        return core;
    }

    public LevelHeightAccessor height() { return this.height; }
    public NovigenBiomeSource biomeSource() { return this.biomes; }
    public int seaLevel() { return this.seaLevel; }
    /** the registries SeedGen builds with (its own copy of the worldgen data, with the houses mods add to villages) */
    public net.minecraft.core.RegistryAccess registryAccess() { return this.structures.registryAccess(); }

    /** the finished chunk; it is shared and must not be changed */
    public SeedChunk chunk(int chunkX, int chunkZ) {
        return this.chunks.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    /**
     * A digest of everything that decides what this core builds: the seed, Novigen and its settings, which features every biome has (which mods add and remove), and
     * which structures stand in which biomes with how many pieces to choose from (which data packs and mods change). LODs stored under another digest were built from something else and have to be built again.
     */
    public String fingerprint() {
        CRC32 crc = new CRC32();
        StringBuilder text = new StringBuilder();
        text.append(VERSION).append('|').append(this.level.getSeed()).append('|').append(this.biomes.isContinental()).append('|').append(this.biomes.fingerprint()).append('|')
                .append(this.level.structureManager().shouldGenerateStructures());
        for (Field field : NovigenConfig.class.getFields()) {
            if (Modifier.isFinal(field.getModifiers()) || !field.getType().isPrimitive() || field.getName().startsWith("gpu")) continue;
            try {
                text.append('|').append(field.getName()).append('=').append(field.get(null));
            } catch (IllegalAccessException e) {
                text.append('|').append(field.getName());
            }
        }
        this.biomes.possibleBiomes().stream().sorted(Comparator.comparing(SeedCore::name)).forEach(biome -> {
            text.append('|').append(name(biome));
            for (HolderSet<PlacedFeature> step : biome.value().getGenerationSettings().features()) {
                text.append('/');
                for (Holder<PlacedFeature> feature : step) text.append(name(feature)).append(',');
            }
        });
        for (Holder<StructureSet> set : this.structures.state().possibleStructureSets()) {
            text.append('|').append(name(set));
            for (StructureSet.StructureSelectionEntry entry : set.value().structures()) {
                text.append('/').append(name(entry.structure())).append('*').append(entry.weight());
                entry.structure().value().biomes().stream().map(SeedCore::name).sorted().forEach(biome -> text.append(',').append(biome));
            }
        }
        this.structures.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).holders().sorted(Comparator.comparing(SeedCore::name))
                .forEach(pool -> text.append('|').append(name(pool)).append('*').append(pool.value().size()));
        crc.update(text.toString().getBytes(StandardCharsets.UTF_8));
        return String.format("%08x", crc.getValue());
    }

    private static String name(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.location().toString()).orElse("?");
    }

    public boolean hasSkyLight() {
        return this.level.dimensionType().hasSkyLight();
    }

    /**
     * Makes the finished chunks of a square and the ring around it (whose blocks take part in the light), so that {@link #chunk} finds them. Threads that work on
     * neighbouring squares need some of the same chunks: what another thread is making is left for the end instead of waiting for it.
     *
     * @param skipped the chunks of the square nobody wants, bit {@code z * size + x}
     */
    public void make(int chunkX, int chunkZ, int size, long skipped) {
        LongArrayList missing = this.missing(this.chunks, chunkX, chunkZ, size, skipped, 1);
        if (missing.isEmpty()) return;
        LongArrayList ground = around(missing, 2);
        ground.removeIf((long key) -> this.grounds.holds(key));
        if (!ground.isEmpty()) {
            int fromX = Integer.MAX_VALUE, fromZ = Integer.MAX_VALUE, toX = Integer.MIN_VALUE, toZ = Integer.MIN_VALUE;
            for (int i = 0; i < ground.size(); i++) {
                int x = ChunkPos.getX(ground.getLong(i)), z = ChunkPos.getZ(ground.getLong(i));
                fromX = Math.min(fromX, x);
                fromZ = Math.min(fromZ, z);
                toX = Math.max(toX, x);
                toZ = Math.max(toZ, z);
            }
            // the banks of rivers are carved by the water up to eight blocks away, and the surface blends biomes over up to twelve
            boolean ahead = GroundAhead.beginMeasured(this.biomes, fromX << 4, fromZ << 4, toX - fromX + 1 << 4, toZ - fromZ + 1 << 4, this.seaLevel, 24, 9);
            try {
                prepare(this.grounds, ground);
            } finally {
                if (ahead) GroundAhead.done(this.biomes);
            }
            GroundAhead.took(ground.size());
        }
        prepare(this.deltas, around(missing, 1));
        prepare(this.chunks, missing);
    }

    private LongArrayList missing(SeedStore<?> store, int chunkX, int chunkZ, int size, long skipped, int ring) {
        LongArrayList missing = new LongArrayList();
        for (int z = -ring; z < size + ring; z++) {
            for (int x = -ring; x < size + ring; x++) {
                boolean wanted = false;
                for (int nz = Math.max(0, z - ring); nz <= Math.min(size - 1, z + ring) && !wanted; nz++) {
                    for (int nx = Math.max(0, x - ring); nx <= Math.min(size - 1, x + ring) && !wanted; nx++) wanted = (skipped >>> nz * size + nx & 1L) == 0L;
                }
                long key = ChunkPos.asLong(chunkX + x, chunkZ + z);
                if (wanted && !store.holds(key)) missing.add(key);
            }
        }
        return missing;
    }

    /** the chunks and everything up to {@code reach} chunks from one of them, row by row */
    private static LongArrayList around(LongArrayList chunks, int reach) {
        LongOpenHashSet all = new LongOpenHashSet();
        for (int i = 0; i < chunks.size(); i++) {
            int x = ChunkPos.getX(chunks.getLong(i)), z = ChunkPos.getZ(chunks.getLong(i));
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dx = -reach; dx <= reach; dx++) all.add(ChunkPos.asLong(x + dx, z + dz));
            }
        }
        LongArrayList sorted = new LongArrayList(all);
        sorted.sort(null); // by z, then x: neighbouring columns share most of their noise
        return sorted;
    }

    private static void prepare(SeedStore<?> store, LongArrayList keys) {
        LongArrayList later = null;
        for (int i = 0; i < keys.size(); i++) {
            if (store.prepare(keys.getLong(i))) continue;
            if (later == null) later = new LongArrayList();
            later.add(keys.getLong(i));
        }
        if (later == null) return;
        for (int i = 0; i < later.size(); i++) store.get(later.getLong(i));
    }

    /** the lowest ground of the chunk seen from straight above (the bottom of a ravine, a river bed, the surface) */
    public int lowestOpen(int chunkX, int chunkZ) {
        return this.ground(chunkX, chunkZ).lowestOpen;
    }

    SeedGround ground(int chunkX, int chunkZ) {
        return this.grounds.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    boolean hasGround(int chunkX, int chunkZ) {
        return this.grounds.holds(ChunkPos.asLong(chunkX, chunkZ));
    }

    /** how many chunks went through each stage, and how much is kept, for the log */
    public String report() {
        long grounds = this.grounds.made(), deltas = this.deltas.made(), chunks = this.chunks.made();
        return String.format(java.util.Locale.ROOT, "ground %,d chunks at %.2f ms, decoration %,d at %.2f ms, finishing %,d at %.2f ms (thread time), %d MB kept", grounds, perChunk(this.groundNanos, grounds),
                deltas, perChunk(this.decorationNanos, deltas), chunks, perChunk(this.mergeNanos, chunks), this.grounds.weight() + this.deltas.weight() + this.chunks.weight() >> 20);
    }

    private static double perChunk(LongAdder nanos, long chunks) {
        return chunks == 0L ? 0.0 : nanos.sum() / 1.0E6 / chunks;
    }

    public void clear() {
        this.grounds.clear();
        this.deltas.clear();
        this.chunks.clear();
    }

    // ------------------------------------------------------------------ ground

    private PalettedContainer<Holder<Biome>> biomeContainer(Holder<Biome>[] biomes) {
        Holder<Biome> first = biomes == null ? this.biomeRegistry.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS) : biomes[0];
        PalettedContainer<Holder<Biome>> container = new PalettedContainer<>(this.biomeRegistry.asHolderIdMap(), first, PalettedContainer.Strategy.SECTION_BIOMES);
        if (biomes != null) {
            for (int i = 0; i < 16; i++) {
                if (biomes[i] == first) continue;
                for (int y = 0; y < 4; y++) container.getAndSetUnchecked(i & 3, y, i >> 2, biomes[i]);
            }
        }
        return container;
    }

    private Holder<Biome> biomeAt(int quartX, int quartY, int quartZ) {
        return this.biomes.getNoiseBiome(quartX, quartY, quartZ, this.structures.randomState().sampler());
    }

    private SeedGround makeGround(int chunkX, int chunkZ) {
        Map<Structure, LongSet> references = Map.of();
        Map<Structure, StructureStart> starts = Map.of();
        List<StructureTerrainBlender.FootprintRegion> regions = List.of();
        if (this.level.structureManager().shouldGenerateStructures()) {
            List<StructureStart> referenced = this.structures.referencedBy(chunkX, chunkZ);
            if (!referenced.isEmpty()) {
                references = new HashMap<>();
                for (StructureStart start : referenced) references.computeIfAbsent(start.getStructure(), s -> new LongOpenHashSet()).add(start.getChunkPos().toLong());
                regions = this.structures.regions(chunkX, chunkZ, referenced);
            }
            starts = this.startsAt(chunkX, chunkZ);
        }
        long started = System.nanoTime();
        BlockState[][] columns = this.columnScratch.get();
        int blockX = chunkX << 4;
        int blockZ = chunkZ << 4;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                NovigenColumns.buildColumn(this.biomes, null, blockX + x, blockZ + z, this.minY, this.worldHeight, this.seaLevel, columns[z << 4 | x], null, regions, false);
            }
        }
        @SuppressWarnings("unchecked")
        Holder<Biome>[] biomes = new Holder[16];
        int top = this.minY + this.worldHeight - 1 >> 2; // the caves under the surface have biomes of their own
        for (int i = 0; i < 16; i++) biomes[i] = this.biomeAt((chunkX << 2) + (i & 3), top, (chunkZ << 2) + (i >> 2));
        SeedGround ground = SeedGround.of(chunkX, chunkZ, this.minY, this.worldHeight, columns, biomes, this.biomeContainer(biomes), starts, references);
        SeedChunk uncarved = SeedChunk.uncarved(ground, this.height, this.biomeRegistry);
        this.generator.carveSurface(this.level.getSeed(), this.structures.randomState(), this.structures.registryAccess(), this.level.getBiomeManager(), regions, uncarved);
        ground = ground.carved(uncarved, this.minY, this.worldHeight);
        this.groundNanos.add(System.nanoTime() - started);
        return ground;
    }

    private Map<Structure, StructureStart> startsAt(int chunkX, int chunkZ) {
        return this.startsAt(chunkX, chunkZ, false);
    }

    /** @param fresh copies that no earlier decoration has touched (pieces remember what they placed), for a decoration run */
    private Map<Structure, StructureStart> startsAt(int chunkX, int chunkZ, boolean fresh) {
        List<StructureStart> here = this.structures.startsAt(chunkX, chunkZ);
        if (here.isEmpty()) return Map.of();
        Map<Structure, StructureStart> starts = new HashMap<>();
        for (StructureStart start : here) starts.put(start.getStructure(), fresh ? this.structures.fresh(start) : start);
        return starts;
    }

    private Map<Structure, StructureStart> freshStarts(Map<Structure, StructureStart> starts) {
        if (starts.isEmpty()) return starts;
        Map<Structure, StructureStart> copies = new HashMap<>();
        starts.forEach((structure, start) -> copies.put(structure, this.structures.fresh(start)));
        return copies;
    }

    // ------------------------------------------------------------------ decoration

    private SeedDelta makeDelta(int chunkX, int chunkZ) {
        SeedChunk[] work = new SeedChunk[9];
        for (int i = 0; i < 9; i++) {
            SeedGround around = this.ground(chunkX + i % 3 - 1, chunkZ + i / 3 - 1);
            work[i] = SeedChunk.over(around, this.height, this.biomeRegistry, this.freshStarts(around.starts));
        }
        long started = System.nanoTime();
        SeedRegion region = new SeedRegion(this.level, chunkX, chunkZ, (x, z) -> {
            int dx = x - chunkX + 1;
            int dz = z - chunkZ + 1;
            if (dx >= 0 && dx < 3 && dz >= 0 && dz < 3) return work[dz * 3 + dx];
            return SeedChunk.far(x, z, this.emptySections, this.height, this.biomeRegistry, this.level.structureManager().shouldGenerateStructures() ? this.startsAt(x, z, true) : Map.of(), this::biomeAt);
        }, this.level.lightUpTo((x, z) -> this.lightTop(work, chunkX, chunkZ, x, z)));
        this.level.setCurrent(region);
        try {
            int lowest = Integer.MAX_VALUE;
            for (SeedChunk near : work) lowest = Math.min(lowest, near.ground.lowestOpen);
            this.generator.decorateSurface(region, work[4], this.level.structureManager().forWorldGenRegion(region), lowest);
        } finally {
            this.level.setCurrent(null);
        }
        SeedDelta delta = new SeedDelta();
        for (int i = 0; i < 9; i++) delta.read(i, work[i]);
        this.decorationNanos.add(System.nanoTime() - started);
        return delta;
    }

    /** see {@link SeedLight}: two sections above the highest one of the chunks around */
    private int lightTop(SeedChunk[] work, int centerX, int centerZ, int chunkX, int chunkZ) {
        int highest = 0;
        for (int z = Math.max(chunkZ - 1, centerZ - 1); z <= Math.min(chunkZ + 1, centerZ + 1); z++) {
            for (int x = Math.max(chunkX - 1, centerX - 1); x <= Math.min(chunkX + 1, centerX + 1); x++) {
                highest = Math.max(highest, work[(z - centerZ + 1) * 3 + x - centerX + 1].ground.highestSection);
            }
        }
        return this.height.getMinSection() + highest + 2;
    }

    // ------------------------------------------------------------------ the finished chunk

    private SeedChunk makeChunk(int chunkX, int chunkZ) {
        SeedDelta[] reaching = new SeedDelta[9];
        SeedGround[] around = new SeedGround[9];
        for (int i = 0; i < 9; i++) {
            int x = chunkX + i % 3 - 1;
            int z = chunkZ + i / 3 - 1;
            reaching[i] = this.deltas.get(ChunkPos.asLong(x, z));
            around[i] = this.ground(x, z);
        }
        long started = System.nanoTime();
        SeedChunk chunk = SeedChunk.over(around[4], this.height, this.biomeRegistry);
        this.lay(chunk, reaching[4], 4, true);
        for (int i = 0; i < 9; i++) {
            // the chunk at slot i of this chunk's neighbourhood sees this one at the opposite slot
            if (i != 4) this.lay(chunk, reaching[i], 8 - i, false);
        }
        this.fitMarked(chunk, reaching);
        this.layRock(chunk, around);
        chunk.finish();
        this.mergeNanos.add(System.nanoTime() - started);
        return chunk;
    }

    /**
     * Fences, panes, torches and ladders that a structure placed one by one join their neighbours when the game first ticks the chunk ({@code postProcessGeneration});
     * here right away. Of the chunks next to this one their own decoration is enough: a structure only writes to the chunk being decorated.
     */
    private void fitMarked(SeedChunk chunk, SeedDelta[] reaching) {
        SeedRegion region = null;
        int chunkX = chunk.getPos().x, chunkZ = chunk.getPos().z;
        for (int i = 0; i < 9; i++) {
            long[] marks = reaching[i].marks[8 - i];
            if (marks == null) continue;
            for (long mark : marks) {
                BlockPos pos = BlockPos.of(mark);
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir() || state.getBlock() instanceof LiquidBlock) continue;
                if (region == null) {
                    region = new SeedRegion(this.level, chunkX, chunkZ, (x, z) -> {
                        if (x == chunkX && z == chunkZ) return chunk;
                        if (Math.abs(x - chunkX) > 1 || Math.abs(z - chunkZ) > 1) return SeedChunk.far(x, z, this.emptySections, this.height, this.biomeRegistry, Map.of(), this::biomeAt);
                        SeedChunk next = SeedChunk.over(this.ground(x, z), this.height, this.biomeRegistry);
                        this.lay(next, reaching[(z - chunkZ + 1) * 3 + x - chunkX + 1], 4, true);
                        return next;
                    }, null);
                }
                try {
                    BlockState fitted = Block.updateFromNeighbourShapes(state, region, pos);
                    if (fitted != state) chunk.put(chunk.getSectionIndex(pos.getY()), pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, fitted);
                } catch (RuntimeException | LinkageError e) {
                    VoxySeedGen.LOGGER.debug("Voxy SeedGen left {} at {} as it was placed", state, pos, e);
                }
            }
        }
    }

    /** what each of the nine decorations that reach a place put there, for looking into a difference */
    String whoWrote(int x, int y, int z) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 9; i++) {
            int chunkX = (x >> 4) + i % 3 - 1;
            int chunkZ = (z >> 4) + i / 3 - 1;
            SeedDelta delta = this.deltas.get(ChunkPos.asLong(chunkX, chunkZ));
            int[] places = delta.places[8 - i];
            if (places == null) continue;
            int wanted = y - this.height.getMinBuildHeight() << 8 | (z & 15) << 4 | x & 15;
            for (int at = 0; at < places.length; at++) {
                if (places[at] == wanted) out.append(' ').append(chunkX).append(',').append(chunkZ).append('=').append(delta.states[8 - i][at]);
            }
        }
        return out.toString();
    }

    private void lay(SeedChunk chunk, SeedDelta delta, int slot, boolean first) {
        int[] places = delta.places[slot];
        if (places == null) return;
        BlockState[] states = delta.states[slot];
        for (int i = 0; i < places.length; i++) {
            int section = places[i] >> 12;
            int at = places[i] & 4095;
            int x = at & 15, z = at >> 4 & 15, y = at >> 8;
            if (!first) {
                long[] touched = chunk.touched(section);
                if (touched != null && (touched[at >> 6] >>> at & 1L) != 0L && SeedDelta.rank(states[i]) <= SeedDelta.rank(chunk.look(section).getBlockState(x, y, z))) continue;
            }
            chunk.put(section, x, y, z, states[i]);
        }
    }

    /** how deep under the lowest ground within {@link #ROCK_AROUND} blocks the rock layers are laid: what is deeper is not seen, not even in the coarsest level of detail, whose voxels are 16 blocks */
    private static final int ROCK_DEPTH = 18;
    private static final int ROCK_AROUND = 16;

    /** the rock layers of a chunk; {@code around} are the grounds of it and its neighbours, row by row */
    private void layRock(SeedChunk chunk, SeedGround[] around) {
        int blockX = chunk.getPos().getMinBlockX();
        int blockZ = chunk.getPos().getMinBlockZ();
        int[] lowest = lowestAround(around);
        RockColumn column = new RockColumn(chunk);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                column.x = x;
                column.z = z;
                int top = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) + 1;
                NovigenRockLayers.applyColumn(column, this.biomes, blockX + x, blockZ + z, Math.max(0, lowest[z * 16 + x] - ROCK_DEPTH), top);
            }
        }
    }

    /** per column (index {@code z * 16 + x}) the lowest ground of the square of columns around it */
    private static int[] lowestAround(SeedGround[] around) {
        int side = 16 + 2 * ROCK_AROUND; // three chunks
        int[] heights = new int[side];
        int[] rows = new int[side * 16]; // the lowest of each row's stretch around x
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) heights[x] = around[(z >> 4) * 3 + (x >> 4)].open[(z & 15) << 4 | x & 15];
            lowestOfStretches(heights, 0, 1, rows, z * 16, 1);
        }
        int[] lowest = new int[256];
        for (int x = 0; x < 16; x++) lowestOfStretches(rows, x, 16, lowest, x, 16);
        return lowest;
    }

    /** of 16 + 2 * around numbers the lowest of each 1 + 2 * around in a row */
    private static void lowestOfStretches(int[] from, int start, int step, int[] to, int toStart, int toStep) {
        for (int i = 0; i < 16; i++) {
            int lowest = Integer.MAX_VALUE;
            for (int k = i; k <= i + 2 * ROCK_AROUND; k++) lowest = Math.min(lowest, from[start + k * step]);
            to[toStart + i * toStep] = lowest;
        }
    }

    private final class RockColumn implements NovigenColumns.Column {
        private final SeedChunk chunk;
        private final int bottom = SeedCore.this.height.getMinBuildHeight();
        private int x, z;

        RockColumn(SeedChunk chunk) {
            this.chunk = chunk;
        }

        @Override
        public BlockState get(int y) {
            int at = y - this.bottom;
            return this.chunk.look(at >> 4).getBlockState(this.x, at & 15, this.z);
        }

        @Override
        public void set(int y, BlockState state) {
            int at = y - this.bottom;
            this.chunk.put(at >> 4, this.x, at & 15, this.z, state);
        }
    }

}
