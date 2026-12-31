package com.ashfall.lod.seedgen;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;

import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.ticks.ProtoChunkTicks;

/**
 * A square of {@value #SIZE} x {@value #SIZE} chunks, built in memory exactly like the server builds real ones.
 *
 * <p>It runs the world's own generator through the game's own steps: structure starts and references, biomes, terrain,
 * then every feature in the game's order. There is deliberately no simplified description of the terrain here, because
 * any second description drifts away from the real chunks. Around the square lies a margin of less finished chunks, as
 * wide as each step needs.
 *
 * <p>Nothing here is ever given to the server: no chunk is loaded, saved or ticked. Runs on any thread but the server's.
 */
final class SeedTile {

    static final int SIZE = 16;

    /** Developer switch: decorate in the opposite order, to measure how much the game itself depends on the order. */
    private static final boolean REVERSED = Boolean.getBoolean("ashfall.seedgen.reversed");

    /** Decorated chunks around the tile: their trees reach into it. */
    private static final int FEATURE_MARGIN = 1;
    private static final int TERRAIN_MARGIN = FEATURE_MARGIN + 1;
    private static final int NOISE_BIOME_MARGIN = TERRAIN_MARGIN + 1;
    /** How far away a structure may start and still reach a chunk, by the game's rules. */
    private static final int STRUCTURE_RANGE = 8;
    private static final int MARGIN = TERRAIN_MARGIN + STRUCTURE_RANGE;
    private static final int WIDTH = SIZE + 2 * MARGIN;
    private static final int STRIP = 10;

    /** Takes the finished chunks of a tile. */
    interface Output {
        void accept(ProtoChunk chunk, SeedLight light);
    }

    /** Lets a long build end early when the world is left. */
    interface Cancel {
        boolean cancelled();
    }

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final RandomState random;
    private final WorldOptions options;
    private final int minChunkX;
    private final int minChunkZ;
    private final int tileX;
    private final int tileZ;
    private final SeedHolder[] holders = new SeedHolder[WIDTH * WIDTH];
    private final Cancel cancel;
    private final SeedFarTerrain far;
    /** Terrain shared with the tiles around, or null to build this tile alone. */
    private final SeedGround.Store grounds;
    private final SeedGround.Store.Entry[] shared = new SeedGround.Store.Entry[WIDTH * WIDTH];
    /** Chunks whose terrain this tile builds itself, and those among them that other tiles wait for. */
    private final boolean[] own = new boolean[WIDTH * WIDTH];
    private final boolean[] promised = new boolean[WIDTH * WIDTH];

    private SeedTile(ServerLevel level, SeedFarTerrain far, SeedGround.Store grounds, int tileX, int tileZ, Cancel cancel) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.random = level.getChunkSource().randomState();
        this.options = level.getServer().getWorldGenSettings().options();
        this.far = far;
        this.grounds = grounds;
        this.tileX = tileX;
        this.tileZ = tileZ;
        this.minChunkX = tileX * SIZE;
        this.minChunkZ = tileZ * SIZE;
        this.cancel = cancel;
    }

    /** Builds the tile and hands over its chunks. Returns false if it was cancelled before anything was handed over. */
    static boolean build(ServerLevel level, SeedGround.Store grounds, int tileX, int tileZ, Cancel cancel, Output output) {
        SeedTile tile = new SeedTile(level, SeedFarTerrain.of(level.getChunkSource().getGenerator()), grounds, tileX, tileZ, cancel);
        SeedThread thread = Thread.currentThread() instanceof SeedThread t ? t : null;
        SeedThread.workFor(level.getServer());
        if (thread != null) {
            thread.tile = tile;
        }
        try {
            return tile.generate() && tile.handOver(output);
        } finally {
            if (thread != null) {
                thread.tile = null;
            }
            tile.breakPromises();
        }
    }

    private interface Step {
        void run(ProtoChunk chunk);
    }

    private boolean generate() {
        // The outer chunks only hold structure starts, so they share one set of empty sections.
        LevelChunkSection[] empty = new ProtoChunk(new ChunkPos(minChunkX, minChunkZ), UpgradeData.EMPTY, level, level.palettedContainerFactory(), null)
                .getSections();
        for (int z = 0; z < WIDTH; z++) {
            for (int x = 0; x < WIDTH; x++) {
                ChunkPos pos = new ChunkPos(minChunkX - MARGIN + x, minChunkZ - MARGIN + z);
                if (!pos.isValid()) {
                    return false;
                }
                boolean outside = Math.min(Math.min(x, z), Math.min(WIDTH - 1 - x, WIDTH - 1 - z)) < MARGIN - NOISE_BIOME_MARGIN;
                holders[z * WIDTH + x] = new SeedHolder(outside
                        ? new ProtoChunk(pos, UpgradeData.EMPTY, empty, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), level,
                                level.palettedContainerFactory(), null)
                        : new ProtoChunk(pos, UpgradeData.EMPTY, level, level.palettedContainerFactory(), null));
            }
        }
        if (!each(MARGIN, ChunkStatus.STRUCTURE_STARTS, this::structureStarts)) {
            return false;
        }
        reserveGrounds();
        return ground() && keepPromises() && takeGrounds()
                && each(FEATURE_MARGIN, ChunkStatus.FEATURES, this::features)
                && (far == null || each(0, null, far::finish))
                && each(0, null, this::joinShapes);
    }

    private static int cell(int x, int z) {
        return (z + MARGIN) * WIDTH + x + MARGIN;
    }

    private void reserveGrounds() {
        boolean[] mine = new boolean[1];
        for (int z = -TERRAIN_MARGIN; z < SIZE + TERRAIN_MARGIN; z++) {
            for (int x = -TERRAIN_MARGIN; x < SIZE + TERRAIN_MARGIN; x++) {
                int cell = cell(x, z);
                SeedGround.Store.Entry entry = grounds == null ? null
                        : grounds.reserve(minChunkX + x, minChunkZ + z, tileX, tileZ, TERRAIN_MARGIN, mine);
                shared[cell] = entry;
                own[cell] = entry == null || mine[0];
                promised[cell] = entry != null && mine[0];
            }
        }
    }

    /** Builds the terrain of all chunks marked as {@link #own} that are not built yet. */
    private boolean ground() {
        if (far != null) {
            return each(TERRAIN_MARGIN, ChunkStatus.STRUCTURE_REFERENCES, this::isOwn, this::structureReferences)
                    && each(TERRAIN_MARGIN, ChunkStatus.TERRAIN, this::isOwn, this::terrain);
        }
        return each(TERRAIN_MARGIN, ChunkStatus.STRUCTURE_REFERENCES, this::isOwn, this::structureReferences)
                && each(NOISE_BIOME_MARGIN, ChunkStatus.NOISE_BIOMES, this::isNextToOwn, this::noiseBiomes)
                && each(TERRAIN_MARGIN, ChunkStatus.BIOMES, this::isOwn, this::biomes)
                && each(TERRAIN_MARGIN, ChunkStatus.TERRAIN, this::isOwn, this::terrain);
    }

    private boolean isOwn(int x, int z) {
        return own[cell(x, z)] && chunk(minChunkX + x, minChunkZ + z).getPersistedStatus().isBefore(ChunkStatus.TERRAIN);
    }

    private boolean isNextToOwn(int x, int z) {
        if (chunk(minChunkX + x, minChunkZ + z).getNoiseBiomeChunk() != null) {
            return false;
        }
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (Math.min(x + dx, z + dz) >= -TERRAIN_MARGIN && Math.max(x + dx, z + dz) < SIZE + TERRAIN_MARGIN && isOwn(x + dx, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Hands over what other tiles wait for. Always before waiting for them, so two tiles never wait for each other. */
    private boolean keepPromises() {
        for (int cell = 0; cell < promised.length; cell++) {
            if (promised[cell]) {
                ProtoChunk chunk = holders[cell].chunk;
                SeedGround ground = SeedGround.of(chunk);
                if (ground == null) {
                    grounds.drop(shared[cell], chunk.getPos().x(), chunk.getPos().z(), tileX, tileZ);
                    shared[cell].ground.cancel(false);
                } else {
                    shared[cell].ground.complete(ground);
                }
                promised[cell] = false;
            }
        }
        return true;
    }

    /** After a failure or a stop: whoever waits builds the ground alone. */
    private void breakPromises() {
        for (int cell = 0; cell < promised.length; cell++) {
            if (promised[cell]) {
                ChunkPos pos = new ChunkPos(minChunkX - MARGIN + cell % WIDTH, minChunkZ - MARGIN + cell / WIDTH);
                grounds.drop(shared[cell], pos.x(), pos.z(), tileX, tileZ);
                shared[cell].ground.cancel(false);
                promised[cell] = false;
            }
        }
    }

    private boolean takeGrounds() {
        long start = System.nanoTime();
        boolean missing = false;
        for (int cell = 0; cell < shared.length; cell++) {
            if (shared[cell] == null || own[cell]) {
                continue;
            }
            SeedGround ground = null;
            while (ground == null) {
                if (cancel.cancelled()) {
                    return false;
                }
                try {
                    ground = shared[cell].ground.get(100, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    // Still being built.
                } catch (CancellationException | ExecutionException e) {
                    break;
                } catch (InterruptedException e) {
                    return false;
                }
            }
            if (ground == null) {
                own[cell] = true;
                missing = true;
                continue;
            }
            ProtoChunk old = holders[cell].chunk;
            ProtoChunk chunk = ground.toChunk(level, old.getPos(), grounds.isLastUse(shared[cell]));
            grounds.used(shared[cell], old.getPos().x(), old.getPos().z(), tileX, tileZ);
            chunk.setAllStarts(old.getAllStarts());
            chunk.setNoiseBiomeChunk(old.getNoiseBiomeChunk());
            holders[cell] = new SeedHolder(chunk);
        }
        time("shared ground", start);
        return !missing || ground();
    }

    private interface Where {
        boolean at(int x, int z);
    }

    private boolean each(int margin, ChunkStatus reached, Step step) {
        return each(margin, reached, (x, z) -> true, step);
    }

    private boolean each(int margin, ChunkStatus reached, Where where, Step step) {
        long start = System.nanoTime();
        int width = SIZE + 2 * margin;
        // Generators keep what they worked out about the land nearby, so the terrain is built in strips and not across the whole tile.
        // The order only matters for the features, which go through the tile like the game does.
        int strip = reached == ChunkStatus.TERRAIN ? STRIP : width;
        for (int from = 0; from < width; from += strip) {
            for (int j = 0; j < width; j++) {
                for (int i = from; i < Math.min(width, from + strip); i++) {
                    if (cancel.cancelled()) {
                        return false;
                    }
                    int x = (REVERSED ? width - 1 - i : i) - margin;
                    int z = (REVERSED ? width - 1 - j : j) - margin;
                    if (!where.at(x, z)) {
                        continue;
                    }
                    ProtoChunk chunk = chunk(minChunkX + x, minChunkZ + z);
                    step.run(chunk);
                    if (reached != null) {
                        chunk.setPersistedStatus(reached);
                    }
                }
            }
        }
        time(reached == null ? "join shapes" : reached.toString(), start);
        return true;
    }

    private boolean handOver(Output output) {
        long start = System.nanoTime();
        SeedLight light = new SeedLight(this::chunk, minChunkX - 1, minChunkZ - 1, SIZE + 2, level.dimensionType().hasSkyLight());
        time("light", start);
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                if (cancel.cancelled()) {
                    return false;
                }
                output.accept(chunk(minChunkX + x, minChunkZ + z), light);
            }
        }
        return true;
    }

    /** Thread time per step over all tiles, for the self check. */
    static final Map<String, LongAdder> TIMES = new ConcurrentHashMap<>();

    private static void time(String step, long start) {
        TIMES.computeIfAbsent(step, s -> new LongAdder()).add(System.nanoTime() - start);
    }

    private SeedHolder holder(int chunkX, int chunkZ) {
        return holders[(chunkZ - minChunkZ + MARGIN) * WIDTH + chunkX - minChunkX + MARGIN];
    }

    /** The chunk if this tile has it at this stage, else null. */
    ProtoChunk chunkInWork(ServerLevel of, int chunkX, int chunkZ, ChunkStatus status) {
        int x = chunkX - minChunkX + MARGIN;
        int z = chunkZ - minChunkZ + MARGIN;
        if (of != level || x < 0 || z < 0 || x >= WIDTH || z >= WIDTH || holders[z * WIDTH + x] == null) {
            return null;
        }
        ProtoChunk chunk = holders[z * WIDTH + x].chunk;
        return chunk.getPersistedStatus().isOrAfter(status) ? chunk : null;
    }

    private ProtoChunk chunk(int chunkX, int chunkZ) {
        return holder(chunkX, chunkZ).chunk;
    }

    private SeedRegion region(ChunkAccess center, ChunkStatus status) {
        ChunkPos pos = center.getPos();
        StaticCache2D<GenerationChunkHolder> around = StaticCache2D.create(pos.x(), pos.z(), STRUCTURE_RANGE, this::holder);
        return new SeedRegion(level, around, ChunkPyramid.GENERATION_PYRAMID.getStepTo(status), center);
    }

    private void structureStarts(ProtoChunk chunk) {
        ChunkPos pos = chunk.getPos();
        if (options.generateStructures() && !SharedConstants.DEBUG_DISABLE_STRUCTURES && (grounds == null || !grounds.hasNoStarts(pos.x(), pos.z()))) {
            generator.createStructures(level.registryAccess(), level.getChunkSource().getGeneratorState(),
                    new SeedStructures(level, options), chunk, level.getStructureTemplateManager(), level.dimension()).join();
            if (grounds != null && chunk.getAllStarts().isEmpty()) {
                grounds.setNoStarts(pos.x(), pos.z());
            }
        }
    }

    private void structureReferences(ProtoChunk chunk) {
        SeedRegion region = region(chunk, ChunkStatus.STRUCTURE_REFERENCES);
        generator.createReferences(region, new SeedStructures(region, options), chunk);
    }

    private void noiseBiomes(ProtoChunk chunk) {
        generator.createNoiseBiomes(random, Blender.empty(), chunk, level.palettedContainerFactory()).join();
    }

    private void biomes(ProtoChunk chunk) {
        NoiseBiomeResolver around = (x, y, z) ->
                chunk(QuartPos.toSection(x), QuartPos.toSection(z)).getNoiseBiomeChunk().getNoiseBiome(x, y, z);
        generator.createBiomes(around, random, chunk).join();
    }

    private void terrain(ProtoChunk chunk) {
        SeedRegion region = region(chunk, ChunkStatus.TERRAIN);
        SeedStructures structures = new SeedStructures(region, options);
        if (far != null) {
            far.terrain(random.seed(), chunk, structures);
            farBiomes(chunk);
        } else {
            Set<Holder<Biome>> biomes = new HashSet<>();
            chunk.collectBiomesInPalette(biomes);
            generator.buildTerrain(chunk, Blender.empty(), random, structures, region, biomes).join();
        }
        Heightmap.primeHeightmaps(chunk, ChunkStatus.FINAL_HEIGHTMAPS);
        Heightmap.copyHeightmap(chunk, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap.copyHeightmap(chunk, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.OCEAN_FLOOR_WG);
    }

    /** The ground is there already, so only the biomes around it are worked out. */
    @SuppressWarnings("unchecked")
    private void farBiomes(ProtoChunk chunk) {
        Holder<Biome>[] columns = new Holder[SeedBiomes.WIDTH * SeedBiomes.WIDTH];
        int minX = chunk.getPos().getMinBlockX() - 4;
        int minZ = chunk.getPos().getMinBlockZ() - 4;
        for (int i = 0; i < columns.length; i++) {
            columns[i] = far.biome(random.seed(), minX + i % SeedBiomes.WIDTH * 4, minZ + i / SeedBiomes.WIDTH * 4);
        }
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) {
            lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i & 15, i >> 4));
            highest = Math.max(highest, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, i & 15, i >> 4));
        }
        chunk.fillBiomes(new SeedBiomes(columns, BiomeManager.obfuscateSeed(random.seed()), lowest - 16, highest + 32));
    }

    private void features(ProtoChunk chunk) {
        chunk.setNoiseBiomeChunk(null);
        SeedRegion region = region(chunk, ChunkStatus.FEATURES);
        SeedStructures structures = new SeedStructures(region, options);
        if (far != null) {
            far.features(region, chunk, structures);
        } else {
            generator.applyBiomeDecoration(region, chunk, structures);
        }
    }

    /** Joins fences, panes and the like to their neighbours, which the game does when a chunk is first used. */
    private void joinShapes(ProtoChunk chunk) {
        ShortList[] marked = chunk.getPostProcessing();
        SeedRegion region = null;
        for (int section = 0; section < marked.length; section++) {
            if (marked[section] == null) {
                continue;
            }
            for (short packed : marked[section].toShortArray()) {
                BlockPos pos = ProtoChunk.unpackOffsetCoordinates(packed, chunk.getSectionYFromSectionIndex(section), chunk.getPos());
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir() || state.getBlock() instanceof LiquidBlock) {
                    continue;
                }
                if (region == null) {
                    region = region(chunk, ChunkStatus.FEATURES);
                }
                BlockState joined = Block.updateFromNeighbourShapes(state, region, pos);
                if (joined != state) {
                    chunk.setBlockState(pos, joined, 0);
                }
            }
        }
    }
}
