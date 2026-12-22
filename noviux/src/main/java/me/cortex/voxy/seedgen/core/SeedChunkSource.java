package me.cortex.voxy.seedgen.core;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.DimensionDataStorage;

/** The chunk source of {@link SeedLevel}: it knows the generator and hands out the chunks the current thread is decorating. It loads and saves nothing. */
final class SeedChunkSource extends ServerChunkCache {
    private SeedLevel seedLevel;
    private ChunkGenerator generator;
    private RandomState randomState;
    private ChunkGeneratorStructureState structureState;

    private SeedChunkSource() {
        super(null, null, null, null, null, null, 0, 0, false, null, null, null);
    }

    static SeedChunkSource create(SeedLevel level, ChunkGenerator generator, RandomState randomState, ChunkGeneratorStructureState structureState) {
        SeedChunkSource source = Phantom.allocate(SeedChunkSource.class);
        source.seedLevel = level;
        source.generator = generator;
        source.randomState = randomState;
        source.structureState = structureState;
        return source;
    }

    @Override public DimensionDataStorage getDataStorage() { return this.seedLevel.getDataStorage(); }
    @Override public ChunkGenerator getGenerator() { return this.generator; }
    @Override public RandomState randomState() { return this.randomState; }
    @Override public ChunkGeneratorStructureState getGeneratorState() { return this.structureState; }
    @Override public Level getLevel() { return this.seedLevel; }
    /** the real one is a threaded engine that belongs to a chunk map; the region and the level answer light questions themselves */
    @Override public ThreadedLevelLightEngine getLightEngine() { return null; }
    @Override public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) { return this.seedLevel.getChunk(chunkX, chunkZ, status, load); }
    @Override public LevelChunk getChunkNow(int chunkX, int chunkZ) { return null; }
    @Override public boolean hasChunk(int chunkX, int chunkZ) { return false; }
    @Override public boolean isPositionTicking(long chunkPos) { return false; }
    @Override public void blockChanged(BlockPos pos) {}
    @Override public void updateChunkForced(ChunkPos pos, boolean add) {}
    @Override public void tick(BooleanSupplier hasTimeLeft, boolean tickChunks) {}
    @Override public void save(boolean flush) {}
    @Override public void close() {}
    @Override public String gatherStats() { return "SeedGen"; }
    @Override public int getLoadedChunksCount() { return 0; }
}
