package com.ashfall.lod.seedgen;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.blending.Blender;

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
    private final SeedHolder[] holders = new SeedHolder[WIDTH * WIDTH];
    private final Cancel cancel;

    private SeedTile(ServerLevel level, int tileX, int tileZ, Cancel cancel) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.random = level.getChunkSource().randomState();
        this.options = level.getServer().getWorldGenSettings().options();
        this.minChunkX = tileX * SIZE;
        this.minChunkZ = tileZ * SIZE;
        this.cancel = cancel;
    }

    /** Builds the tile and hands over its chunks. Returns false if it was cancelled before anything was handed over. */
    static boolean build(ServerLevel level, int tileX, int tileZ, Cancel cancel, Output output) {
        SeedTile tile = new SeedTile(level, tileX, tileZ, cancel);
        return tile.generate() && tile.handOver(output);
    }

    private interface Step {
        void run(ProtoChunk chunk);
    }

    private boolean generate() {
        for (int z = 0; z < WIDTH; z++) {
            for (int x = 0; x < WIDTH; x++) {
                ChunkPos pos = new ChunkPos(minChunkX - MARGIN + x, minChunkZ - MARGIN + z);
                if (!pos.isValid()) {
                    return false;
                }
                holders[z * WIDTH + x] = new SeedHolder(
                        new ProtoChunk(pos, UpgradeData.EMPTY, level, level.palettedContainerFactory(), null));
            }
        }
        return each(MARGIN, ChunkStatus.STRUCTURE_STARTS, this::structureStarts)
                && each(TERRAIN_MARGIN, ChunkStatus.STRUCTURE_REFERENCES, this::structureReferences)
                && each(NOISE_BIOME_MARGIN, ChunkStatus.NOISE_BIOMES, this::noiseBiomes)
                && each(TERRAIN_MARGIN, ChunkStatus.BIOMES, this::biomes)
                && each(TERRAIN_MARGIN, ChunkStatus.TERRAIN, this::terrain)
                && each(FEATURE_MARGIN, ChunkStatus.FEATURES, this::features)
                && each(0, null, this::joinShapes);
    }

    private boolean each(int margin, ChunkStatus reached, Step step) {
        long start = System.nanoTime();
        int width = SIZE + 2 * margin;
        for (int j = 0; j < width; j++) {
            for (int i = 0; i < width; i++) {
                if (cancel.cancelled()) {
                    return false;
                }
                int x = (REVERSED ? width - 1 - i : i) - margin;
                int z = (REVERSED ? width - 1 - j : j) - margin;
                ProtoChunk chunk = chunk(minChunkX + x, minChunkZ + z);
                step.run(chunk);
                if (reached != null) {
                    chunk.setPersistedStatus(reached);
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

    private ProtoChunk chunk(int chunkX, int chunkZ) {
        return holder(chunkX, chunkZ).chunk;
    }

    private SeedRegion region(ChunkAccess center, ChunkStatus status) {
        ChunkPos pos = center.getPos();
        StaticCache2D<GenerationChunkHolder> around = StaticCache2D.create(pos.x(), pos.z(), STRUCTURE_RANGE, this::holder);
        return new SeedRegion(level, around, ChunkPyramid.GENERATION_PYRAMID.getStepTo(status), center);
    }

    private void structureStarts(ProtoChunk chunk) {
        if (options.generateStructures() && !SharedConstants.DEBUG_DISABLE_STRUCTURES) {
            generator.createStructures(level.registryAccess(), level.getChunkSource().getGeneratorState(),
                    new SeedStructures(level, options), chunk, level.getStructureTemplateManager(), level.dimension()).join();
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
        Set<Holder<Biome>> biomes = new HashSet<>();
        chunk.collectBiomesInPalette(biomes);
        generator.buildTerrain(chunk, Blender.empty(), random, new SeedStructures(region, options), region, biomes).join();
        Heightmap.primeHeightmaps(chunk, ChunkStatus.FINAL_HEIGHTMAPS);
        Heightmap.copyHeightmap(chunk, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap.copyHeightmap(chunk, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.OCEAN_FLOOR_WG);
    }

    private void features(ProtoChunk chunk) {
        chunk.setNoiseBiomeChunk(null);
        SeedRegion region = region(chunk, ChunkStatus.FEATURES);
        generator.applyBiomeDecoration(region, chunk, new SeedStructures(region, options));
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
