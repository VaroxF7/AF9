package me.cortex.voxy.forge.mapsync;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * One map mod that LOD chunks are pushed into. Implementations only use reflection on the map mod (no compile time dependency, nothing of the mod is
 * copied), and are only created when the mod is loaded.
 */
interface MapTarget {
    /** short id, also names the progress file */
    String id();

    /** true when this target must be fed from the client thread (the map mod's queue is not thread safe), false = worker thread */
    boolean clientThread();

    /** the map mod is ready for the current world (a world is open, its mapping is on) */
    boolean ready(ClientLevel level);

    /** true when the map mod already holds a real map of this chunk that must not be replaced by LOD data */
    boolean hasRealData(ClientLevel level, int cx, int cz);

    /** hands the stand-in chunk to the map mod; false = busy, try again later */
    boolean submit(ClientLevel level, LevelChunk chunk);

    /** all LOD chunks of one 32x32 chunk map region have been handed over: the map mod may write the region out and drop it from memory */
    default void regionFinished(ClientLevel level, int regionX, int regionZ) {}

    /** how many chunks the map mod still has queued (used to throttle) */
    int backlog();
}
