package com.ashfall.lod.seedgen;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fills the far terrain around the player with chunks from {@link SeedTile}, nearest first, on low-priority threads.
 * Follows the player: when they move, whatever is missing around the new place comes next.
 */
final class SeedGenerator {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen");
    private static final int SIZE = SeedTile.SIZE;
    private static final int BLOCK = SeedGround.Store.BLOCK;
    private static final int CHUNKS_PER_TILE = SIZE * SIZE;
    /** After this many failed tiles in a row something is wrong with the world itself, so trying on only fills the log. */
    private static final int MAX_FAILURES = 8;
    /** How many tiles one search looks up in the LOD store before it lets other threads in. */
    private static final int LOOKUPS_PER_SEARCH = 32;
    private static final long NOTHING = ChunkPos.INVALID_CHUNK_POS;
    private static final long SEARCH_ON = NOTHING - 1;

    private record Goal(int centerX, int centerZ, int radius, int viewDistance, int threads) {
    }

    final ServerLevel level;
    final SeedTarget target;

    private final List<Thread> workers = new ArrayList<>();
    private final LongOpenHashSet done = new LongOpenHashSet();
    private final LongOpenHashSet building = new LongOpenHashSet();
    private final SeedGround.Store grounds = new SeedGround.Store();
    private final boolean rebuild;
    private volatile boolean stopped;
    /** Written by the client thread without the lock, so a long search never delays a frame. */
    private volatile Goal goal;
    private Goal searched;
    /** The nearest ring of blocks that may still have work, for the goal last searched. */
    private int firstRing;
    private volatile boolean finished;
    private int failures;
    private volatile String error;
    private long builtChunks;
    private long busySince;
    private long busyNanos;

    /**
     * @param rebuild  build chunks again that an earlier SeedGen run already stored
     * @param previous the generator to go on from, or null; only counts if it worked for the same world
     */
    SeedGenerator(ServerLevel level, SeedTarget target, boolean rebuild, SeedGenerator previous) {
        this.level = level;
        this.target = target;
        this.rebuild = rebuild;
        if (previous != null && previous.level == level && previous.target == target) {
            synchronized (previous) {
                done.addAll(previous.done);
            }
        }
    }

    /** Tells the generator where to work. Cheap; called every tick, always from the same thread. */
    void update(int chunkX, int chunkZ, int radiusChunks, int realViewDistance, int threads) {
        Goal wanted = new Goal(chunkX, chunkZ, radiusChunks, realViewDistance, threads);
        if (stopped || wanted.equals(goal)) {
            return;
        }
        goal = wanted;
        finished = false;
        synchronized (workers) {
            workers.removeIf(worker -> !worker.isAlive());
            while (workers.size() < threads && error == null) {
                int index = workers.size();
                Thread worker = new SeedThread(() -> work(index), "ashfall-seedgen-" + index);
                workers.add(worker);
                worker.start();
            }
        }
    }

    /** Ends all work soon, without waiting for it. */
    void stop() {
        stopped = true;
    }

    /** Stops all work and waits until no thread uses the world any more. */
    void stopAndWait() {
        stopped = true;
        List<Thread> running;
        synchronized (workers) {
            running = new ArrayList<>(workers);
        }
        for (Thread worker : running) {
            worker.interrupt();
        }
        long deadline = System.nanoTime() + 10_000_000_000L;
        for (Thread worker : running) {
            try {
                worker.join(Math.max(1, (deadline - System.nanoTime()) / 1_000_000));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (worker.isAlive()) {
                LOGGER.warn("{} is still finishing a chunk while the world closes", worker.getName());
            }
        }
    }

    private void work(int index) {
        while (true) {
            long tile;
            synchronized (this) {
                if (stopped || error != null) {
                    return;
                }
                tile = index < goal.threads ? next() : NOTHING;
                if (tile == NOTHING && index < goal.threads && building.isEmpty() && searched == goal) {
                    finished = true;
                }
                if (tile != NOTHING && tile != SEARCH_ON) {
                    if (building.isEmpty()) {
                        busySince = System.nanoTime();
                    }
                    building.add(tile);
                }
            }
            if (tile == SEARCH_ON) {
                continue;
            }
            if (tile == NOTHING) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    return;
                }
                continue;
            }
            boolean ok = false;
            Throwable failure = null;
            try {
                ok = SeedTile.build(level, grounds, ChunkPos.getX(tile), ChunkPos.getZ(tile), () -> stopped,
                        (chunk, light) -> target.accept(chunk, light::light));
            } catch (Throwable t) {
                failure = t;
            }
            synchronized (this) {
                building.remove(tile);
                if (building.isEmpty()) {
                    busyNanos += System.nanoTime() - busySince;
                }
                if (stopped) {
                    return;
                }
                // A tile that failed is not tried again in this session, or it would block everything behind it.
                done.add(tile);
                if (ok) {
                    builtChunks += CHUNKS_PER_TILE;
                    failures = 0;
                } else if (failure != null) {
                    LOGGER.error("SeedGen could not build the chunks from {}, {}", ChunkPos.getX(tile) * SIZE, ChunkPos.getZ(tile) * SIZE, failure);
                    if (++failures >= MAX_FAILURES) {
                        error = String.valueOf(failure);
                        LOGGER.error("SeedGen stopped after {} failures in a row", failures);
                    }
                }
            }
        }
    }

    private long next() {
        Goal now = goal;
        if (searched == null || now.centerX != searched.centerX || now.centerZ != searched.centerZ
                || now.radius != searched.radius || now.viewDistance != searched.viewDistance) {
            firstRing = 0;
        }
        searched = now;
        int lookups = 0;
        int blockX = Math.floorDiv(now.centerX, BLOCK * SIZE);
        int blockZ = Math.floorDiv(now.centerZ, BLOCK * SIZE);
        int rings = now.radius / (BLOCK * SIZE) + 1;
        for (int ring = firstRing; ring <= rings; ring++) {
            boolean open = false;
            for (int dz = -ring; dz <= ring; dz++) {
                int step = Math.abs(dz) == ring ? 1 : Math.max(1, 2 * ring);
                for (int dx = -ring; dx <= ring; dx += step) {
                    // Whole blocks one after the other, because the tiles of a block share their terrain.
                    long nearest = NOTHING;
                    long nearestDistance = Long.MAX_VALUE;
                    for (int i = 0; i < BLOCK * BLOCK; i++) {
                        int x = (blockX + dx) * BLOCK + i % BLOCK;
                        int z = (blockZ + dz) * BLOCK + i / BLOCK;
                        long tile = ChunkPos.pack(x, z);
                        if (done.contains(tile) || !inRange(now, x, z)) {
                            continue;
                        }
                        if (building.contains(tile) || inView(now, x, z)) {
                            open = true;
                            continue;
                        }
                        if (++lookups > LOOKUPS_PER_SEARCH) {
                            return SEARCH_ON;
                        }
                        if (stored(x, z)) {
                            done.add(tile);
                            continue;
                        }
                        long distance = distance(now, x, z);
                        if (distance < nearestDistance) {
                            nearestDistance = distance;
                            nearest = tile;
                        }
                    }
                    if (nearest != NOTHING) {
                        return nearest;
                    }
                }
            }
            if (!open && ring == firstRing) {
                firstRing++;
            }
        }
        return NOTHING;
    }

    private static boolean inRange(Goal now, int tileX, int tileZ) {
        return distance(now, tileX, tileZ) <= (long) now.radius * now.radius;
    }

    private static long distance(Goal now, int tileX, int tileZ) {
        long dx = tileX * SIZE + SIZE / 2 - now.centerX;
        long dz = tileZ * SIZE + SIZE / 2 - now.centerZ;
        return dx * dx + dz * dz;
    }

    /** The server is about to send all chunks of this tile anyway. */
    private static boolean inView(Goal now, int tileX, int tileZ) {
        int near = now.viewDistance - 1;
        return tileX * SIZE >= now.centerX - near && tileX * SIZE + SIZE - 1 <= now.centerX + near
                && tileZ * SIZE >= now.centerZ - near && tileZ * SIZE + SIZE - 1 <= now.centerZ + near;
    }

    private boolean stored(int tileX, int tileZ) {
        for (int z = tileZ * SIZE; z < tileZ * SIZE + SIZE; z++) {
            for (int x = tileX * SIZE; x < tileX * SIZE + SIZE; x++) {
                if (rebuild ? !target.hasRealChunk(x, z) : !target.hasChunk(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    boolean isFinished() {
        return finished;
    }

    synchronized String status() {
        Goal now = goal;
        if (error != null) {
            return "stopped after repeated errors, see the log: " + error;
        }
        long nanos = busyNanos + (building.isEmpty() ? 0 : System.nanoTime() - busySince);
        double speed = nanos < 1_000_000_000L ? 0 : builtChunks * 1e9 / nanos;
        if (finished) {
            return "everything within " + now.radius + " chunks is built (" + builtChunks + " chunks this session)";
        }
        int tileX = Math.floorDiv(now.centerX, SIZE);
        int tileZ = Math.floorDiv(now.centerZ, SIZE);
        int rings = now.radius / SIZE + 1;
        long total = 0;
        long ready = 0;
        for (int dz = -rings; dz <= rings; dz++) {
            for (int dx = -rings; dx <= rings; dx++) {
                if (inRange(now, tileX + dx, tileZ + dz)) {
                    total++;
                    if (done.contains(ChunkPos.pack(tileX + dx, tileZ + dz)) || inView(now, tileX + dx, tileZ + dz)) {
                        ready++;
                    }
                }
            }
        }
        String text = String.format(java.util.Locale.ROOT, "%.1f%% of %d chunks around you, %d built this session, %.0f chunks/s on %d thread%s",
                100.0 * ready / Math.max(1, total), total * CHUNKS_PER_TILE, builtChunks, speed, now.threads, now.threads == 1 ? "" : "s");
        if (speed > 0) {
            long minutes = Math.round((total - ready) * CHUNKS_PER_TILE / speed / 60);
            text += ", about " + (minutes < 1 ? "a minute" : minutes + " min") + " left";
        }
        return text;
    }
}
