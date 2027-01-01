package com.ashfall.lod.render;

import com.ashfall.lod.world.ChunkSnapshot;
import com.ashfall.lod.world.LodWorkers;
import com.ashfall.lod.world.LodWorld;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Passes the chunks the client receives on to the LOD, on the client thread.
 *
 * <p>A chunk is taken shortly after it arrived with its light, again a moment after it was changed, and a last time when
 * it is unloaded with changes that were not taken yet.
 */
final class ChunkIntake {

    private static final int PER_TICK = 24;
    private static final int MOST_WAITING = 512;
    private static final long NEW_CHUNK_DELAY = 2;
    private static final long CHANGE_DELAY = 40;

    private final LodWorkers workers;
    /** Chunk position to the tick from which on it is taken. */
    private final Long2LongLinkedOpenHashMap due = new Long2LongLinkedOpenHashMap();
    private long tick;

    ChunkIntake(LodWorkers workers) {
        this.workers = workers;
    }

    boolean isEmpty() {
        return due.isEmpty();
    }

    void clear() {
        due.clear();
    }

    /** Takes all chunks that are already loaded, for when the LOD starts in the middle of a session. */
    void takeLoaded(ClientLevel level, int centerX, int centerZ, int radius) {
        for (int z = -radius; z <= radius; z++) {
            for (int x = -radius; x <= radius; x++) {
                if (level.getChunkSource().getChunkNow(centerX + x, centerZ + z) != null) {
                    chunkLoaded(centerX + x, centerZ + z);
                }
            }
        }
    }

    void chunkLoaded(int chunkX, int chunkZ) {
        due.put(ChunkPos.pack(chunkX, chunkZ), tick + NEW_CHUNK_DELAY);
    }

    void chunkChanged(int chunkX, int chunkZ) {
        due.putIfAbsent(ChunkPos.pack(chunkX, chunkZ), tick + CHANGE_DELAY);
    }

    void chunkUnloaded(LevelChunk chunk, ClientLevel level, LodWorld world) {
        ChunkPos pos = chunk.getPos();
        if (due.containsKey(pos.pack())) {
            due.remove(pos.pack());
            if (world != null && hasLight(level, pos.x(), pos.z())) {
                take(chunk, level, world);
            }
        }
    }

    private static boolean hasLight(ClientLevel level, int chunkX, int chunkZ) {
        return level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(chunkX, chunkZ));
    }

    void tick(ClientLevel level, LodWorld world) {
        tick++;
        int taken = 0;
        var it = due.long2LongEntrySet().fastIterator();
        while (it.hasNext() && taken < PER_TICK && workers.dataWaiting() < MOST_WAITING) {
            var entry = it.next();
            if (entry.getLongValue() > tick) {
                continue;
            }
            int chunkX = ChunkPos.getX(entry.getLongKey());
            int chunkZ = ChunkPos.getZ(entry.getLongKey());
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                it.remove();
            } else if (hasLight(level, chunkX, chunkZ)) {
                it.remove();
                take(chunk, level, world);
                taken++;
            }
        }
    }

    private void take(LevelChunk chunk, ClientLevel level, LodWorld world) {
        ChunkSnapshot snapshot = ChunkSnapshot.of(chunk, level.getLightEngine());
        workers.submitData(() -> snapshot.ingest(world));
    }
}
