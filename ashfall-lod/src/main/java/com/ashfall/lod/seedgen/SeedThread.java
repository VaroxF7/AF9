package com.ashfall.lod.seedgen;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import net.minecraft.TracingExecutor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * A thread of SeedGen, with the lowest priority.
 *
 * <p>The game's generator hands its slow steps to the worker pool that also builds real chunks and chunk meshes. On these threads the work
 * stays where it is ({@code UtilMixin}), so that SeedGen never makes the game itself wait and uses exactly as many threads as it was given.
 */
public final class SeedThread extends Thread {

    /** Runs everything at once on the calling thread. */
    public static final TracingExecutor DIRECT = new TracingExecutor(new AbstractExecutorService() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    });

    /** The tile this thread is building, or null. */
    SeedTile tile;
    private MinecraftServer server;
    private final boolean keepsWork;

    public boolean keepsWork() {
        return keepsWork;
    }

    /** The server whose land this thread works on, or null before it started. */
    public MinecraftServer server() {
        return server;
    }

    /** Says whose land the current thread works on from here on, if it is one of SeedGen's. */
    static void workFor(MinecraftServer server) {
        if (Thread.currentThread() instanceof SeedThread thread) {
            thread.server = server;
        }
    }

    /**
     * What this thread gets when it asks a level for a chunk.
     *
     * @return the chunk of the tile in work; an empty one if the caller insists on a chunk that is not there; else null
     */
    public ChunkAccess chunkFor(ServerLevel level, int chunkX, int chunkZ, ChunkStatus status, boolean load) {
        ChunkAccess chunk = status == ChunkStatus.FULL || tile == null ? null : tile.chunkInWork(level, chunkX, chunkZ, status);
        if (chunk != null || !load) {
            return chunk;
        }
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        return new EmptyLevelChunk(level, pos, level.getUncachedBiome(pos.getMiddleBlockX(), level.getSeaLevel(), pos.getMiddleBlockZ()));
    }

    SeedThread(Runnable work, String name) {
        this(work, name, true);
    }

    /** @param keepsWork false for a thread that only prepares: there the search for all strongholds of a world may go to the game's worker pool as usual */
    SeedThread(Runnable work, String name, boolean keepsWork) {
        super(work, name);
        this.keepsWork = keepsWork;
        setDaemon(true);
        setPriority(MIN_PRIORITY);
    }
}
