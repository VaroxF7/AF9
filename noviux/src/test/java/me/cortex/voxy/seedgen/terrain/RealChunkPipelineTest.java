package me.cortex.voxy.seedgen.terrain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealChunkPipelineTest {

    @Test
    void sortedStripeLocksAreDeadlockFreeAndMutuallyExclusiveOnOverlappingBoxes() throws Exception {
        RealChunkPipeline.SortedStripeLocks locks = new RealChunkPipeline.SortedStripeLocks();
        final int gridRadius = 6;
        final int gridSide = gridRadius * 2 + 1;
        final AtomicInteger[] owners = new AtomicInteger[gridSide * gridSide];
        for (int i = 0; i < owners.length; i++) {
            owners[i] = new AtomicInteger(0);
        }

        int threads = 16;
        int itersPerThread = 400;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            final long seed = 1000L + t;
            futures.add(pool.submit(() -> {
                Random rng = new Random(seed);
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }

                for (int it = 0; it < itersPerThread; it++) {
                    int cx = rng.nextInt(9) - 4; // [-4, 4], box radius 2 fits inside [-6, 6]
                    int cz = rng.nextInt(9) - 4;
                    locks.withBoxLock(cx, cz, 2, () -> {
                        // Claim every cell inside the 5x5 box; no other overlapping thread may hold any of them.
                        for (int dz = -2; dz <= 2; dz++) {
                            for (int dx = -2; dx <= 2; dx++) {
                                int gx = (cx + dx) + gridRadius;
                                int gz = (cz + dz) + gridRadius;
                                int prev = owners[gz * gridSide + gx].incrementAndGet();
                                assertEquals(1, prev, "Concurrent ownership detected at chunk (" + (cx + dx) + ", " + (cz + dz) + ")");
                            }
                        }
                        Thread.onSpinWait();
                        for (int dz = -2; dz <= 2; dz++) {
                            for (int dx = -2; dx <= 2; dx++) {
                                int gx = (cx + dx) + gridRadius;
                                int gz = (cz + dz) + gridRadius;
                                owners[gz * gridSide + gx].decrementAndGet();
                            }
                        }
                    });
                }
            }));
        }

        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS), "Stripe locks deadlocked or timed out");
        for (Future<?> f : futures) {
            f.get();
        }
    }

    @Test
    void boundedStartCacheRespectsCapacityAndLruOrder() {
        RealChunkPipeline.BoundedStartCache<String> cache = new RealChunkPipeline.BoundedStartCache<>(16);
        for (int i = 0; i < 16; i++) {
            cache.put(i, "val-" + i);
        }
        assertEquals(16, cache.size());

        // Touch key 0 so key 1 becomes the eldest entry.
        assertEquals("val-0", cache.get(0));
        cache.put(16, "val-16");

        assertEquals(16, cache.size());
        assertEquals("val-0", cache.get(0));
        assertNull(cache.get(1));
        assertEquals("val-16", cache.get(16));
    }

    @Test
    void pinnedSlotCacheNeverEvictsPinnedSlotsAndEvictsCleanlyOutsideLockOnUnpin() {
        List<String> evictedPayloads = new ArrayList<>();
        RealChunkPipeline.PinnedSlotCache<String>[] ref = new RealChunkPipeline.PinnedSlotCache[1];
        RealChunkPipeline.PinnedSlotCache<String> cache = new RealChunkPipeline.PinnedSlotCache<>(16, slot -> {
            // Verify onEvict runs outside the internal lock by querying cache.size() safely.
            int sz = ref[0].size();
            assertTrue(sz >= 0);
            evictedPayloads.add(slot.payload());
        });
        ref[0] = cache;

        // Pin 20 entries (> maxSlots=16): none may be evicted while pinned.
        List<RealChunkPipeline.PinnedSlotCache.Slot<String>> pinned = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            final int id = i;
            pinned.add(cache.getOrCreatePinned(id, 0, () -> "chunk-" + id));
        }
        assertEquals(20, cache.size());
        assertEquals(0, evictedPayloads.size());

        // Unpin the first 4 -> immediate eviction down to 16.
        for (int i = 0; i < 4; i++) {
            cache.unpin(pinned.get(i));
        }
        assertEquals(16, cache.size());
        assertEquals(4, evictedPayloads.size());

        // Remaining 16 remain retrievable without recreating.
        for (int i = 4; i < 20; i++) {
            RealChunkPipeline.PinnedSlotCache.Slot<String> s = cache.getPinnedIfPresent(i, 0);
            assertNotNull(s);
            assertEquals("chunk-" + i, s.payload());
            cache.unpin(s);
            cache.unpin(pinned.get(i));
        }
        assertEquals(16, cache.size());
    }

    @Test
    void dynamicTreeSeedMixerIsDeterministicAndCoordinateSensitive() {
        long s1 = DynamicTreeDeterminism.mixTreeSeed(2114088839511785313L, 128, 72, -304);
        long s2 = DynamicTreeDeterminism.mixTreeSeed(2114088839511785313L, 128, 72, -304);
        long sAdjX = DynamicTreeDeterminism.mixTreeSeed(2114088839511785313L, 129, 72, -304);
        long sAdjY = DynamicTreeDeterminism.mixTreeSeed(2114088839511785313L, 128, 73, -304);
        long sAdjZ = DynamicTreeDeterminism.mixTreeSeed(2114088839511785313L, 128, 72, -303);
        long sWorld = DynamicTreeDeterminism.mixTreeSeed(999L, 128, 72, -304);

        assertEquals(s1, s2);
        assertTrue(s1 != sAdjX && s1 != sAdjY && s1 != sAdjZ && s1 != sWorld);
    }

    @Test
    void poissonRetentionQueuePreservesChunksUntilCapThenPrunesEldest() {
        List<String> pruned = new ArrayList<>();
        var queue = new DynamicTreeDeterminism.PoissonRetentionQueue(3);

        queue.retain(10, -20, (x, z) -> pruned.add(x + "," + z));
        queue.retain(11, -20, (x, z) -> pruned.add(x + "," + z));
        queue.retain(12, -20, (x, z) -> pruned.add(x + "," + z));
        assertEquals(3, queue.size());
        assertEquals(0, pruned.size());

        // Touching an existing chunk moves it to MRU without pruning.
        queue.retain(10, -20, (x, z) -> pruned.add(x + "," + z));
        assertEquals(3, queue.size());
        assertEquals(0, pruned.size());

        // Exceeding cap prunes the oldest (11, -20).
        queue.retain(13, -20, (x, z) -> pruned.add(x + "," + z));
        assertEquals(3, queue.size());
        assertEquals(List.of("11,-20"), pruned);
    }
}
