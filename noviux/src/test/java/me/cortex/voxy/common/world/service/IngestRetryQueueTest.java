package me.cortex.voxy.common.world.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IngestRetryQueueTest {
    @Test
    void chunksWhoseLightComesVeryLateAreStillRecorded() {
        var queue = new IngestRetryQueue<Integer>();
        for (int i = 0; i < 600; i++) queue.add(i, i, 0);
        var lit = new HashSet<Integer>();
        int recorded = 0;
        for (long tick = 1; tick <= 20_000; tick++) recorded += queue.run(tick, 8, lit::contains);
        assertEquals(0, recorded);
        assertEquals(600, queue.size(), "nothing is dropped while the light is missing");
        assertEquals(600, queue.waitingLongerThan(20_000, 600));
        for (int i = 0; i < 600; i++) lit.add(i);
        for (long tick = 20_001; tick <= 20_100; tick++) recorded += queue.run(tick, 8, lit::contains);
        assertEquals(600, recorded);
        assertTrue(queue.isEmpty());
    }

    @Test
    void readyChunksAreNotHeldUpByWaitingOnes() {
        var queue = new IngestRetryQueue<Integer>();
        for (int i = 0; i < 1000; i++) queue.add(i, i, 0);
        //only the last ten have light
        var done = new ArrayList<Integer>();
        for (long tick = 1; tick <= 200; tick++) {
            queue.run(tick, 8, v -> {
                if (v < 990) return false;
                done.add(v);
                return true;
            });
        }
        assertEquals(10, done.size());
        assertEquals(990, queue.size());
    }

    @Test
    void failedEntriesPauseAndKeepWithinBudget() {
        var queue = new IngestRetryQueue<String>();
        for (int i = 0; i < 20; i++) queue.add(i, "c" + i, 0);
        var calls = new ArrayList<String>();
        queue.run(1, 8, v -> { calls.add(v); return false; });
        assertEquals(8, calls.size());
        for (int tries = 1; tries < 200; tries++) assertTrue(IngestRetryQueue.pauseAfter(tries) >= 1 && IngestRetryQueue.pauseAfter(tries) <= 20);
    }

    @Test
    void newerChunkReplacesOlderAndRemoveForgetsIt() {
        var queue = new IngestRetryQueue<String>();
        queue.add(5, "old", 0);
        queue.add(5, "new", 1);
        assertEquals(1, queue.size());
        assertEquals("new", queue.remove(5));
        assertEquals(null, queue.remove(5));
        assertEquals(0, queue.run(2, 8, v -> true));
    }
}
