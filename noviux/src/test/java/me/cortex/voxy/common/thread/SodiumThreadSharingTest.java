package me.cortex.voxy.common.thread;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SodiumThreadSharingTest {

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    void sharedSodiumWorkersRunVoxyWorkAndPrioritizeLocalJobs() throws InterruptedException {
        UnifiedServiceThreadPool pool = new UnifiedServiceThreadPool();
        AtomicBoolean contribute = new AtomicBoolean(true);
        AtomicInteger topologyEvents = new AtomicInteger();
        SodiumChunkThreadCoordinator.configureCallbacks(contribute::get, topologyEvents::incrementAndGet);

        Semaphore localSem = new Semaphore(0);
        AtomicBoolean running = new AtomicBoolean(true);
        SodiumQueueWaiter waiter = new SodiumQueueWaiter(localSem, running::get);

        AtomicInteger localRan = new AtomicInteger();
        AtomicInteger voxyRan = new AtomicInteger();
        AtomicBoolean allowVoxy = new AtomicBoolean(true);
        CountDownLatch allLocalDone = new CountDownLatch(60);

        List<Thread> workers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Thread t = new Thread(() -> {
                try {
                    while (running.get()) {
                        waiter.acquireLocalOrHelpVoxy();
                        if (!running.get()) {
                            break;
                        }
                        localRan.incrementAndGet();
                        allLocalDone.countDown();
                    }
                } catch (InterruptedException ignored) {
                }
            }, "Test-Sodium-Worker-" + i);
            t.start();
            workers.add(t);
        }

        try {
            SodiumChunkThreadCoordinator.onBuilderCreated(waiter, workers.size());
            assertEquals(4, SodiumChunkThreadCoordinator.getActiveWorkerCount());
            assertTrue(topologyEvents.get() >= 1);

            Service svc = pool.serviceManager.createService(
                    () -> new me.cortex.voxy.common.util.Pair<>(voxyRan::incrementAndGet, () -> {}),
                    100,
                    "TestSharedService",
                    allowVoxy::get
            );

            // Queue Voxy jobs while dedicated Voxy worker count is 0 -> Sodium threads must run them
            for (int i = 0; i < 200; i++) {
                svc.execute();
            }
            svc.blockTillEmpty();
            assertEquals(200, voxyRan.get());

            // Stall Voxy with rate-limiter, then burst local jobs -> local jobs must NOT stall or lose permits
            allowVoxy.set(false);
            for (int i = 0; i < 40; i++) {
                svc.execute();
            }
            Thread.sleep(25);
            for (int i = 0; i < 60; i++) {
                waiter.releaseLocal(1);
            }
            assertTrue(allLocalDone.await(5, TimeUnit.SECONDS), "Local jobs must preempt rate-limited Voxy tasks");
            assertEquals(60, localRan.get());

            allowVoxy.set(true);
            svc.blockTillEmpty();
            assertEquals(240, voxyRan.get());

            svc.shutdown();
        } finally {
            running.set(false);
            waiter.shutdown(workers.size() + 4);
            SodiumChunkThreadCoordinator.onBuilderShutdown(waiter);
            for (Thread w : workers) {
                w.join(2000);
                assertFalse(w.isAlive(), "Worker thread must exit promptly on shutdown");
            }
            assertEquals(0, SodiumChunkThreadCoordinator.getActiveWorkerCount());
            pool.shutdown();
            SodiumChunkThreadCoordinator.configureCallbacks(null, null);
        }
    }

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    void togglingDontUseSodiumAndReplacingVoxySessionsNeverDeadlocks() throws InterruptedException {
        AtomicBoolean contribute = new AtomicBoolean(true);
        SodiumChunkThreadCoordinator.configureCallbacks(contribute::get, () -> {});

        Semaphore localSem = new Semaphore(0);
        AtomicBoolean running = new AtomicBoolean(true);
        SodiumQueueWaiter waiter = new SodiumQueueWaiter(localSem, running::get);
        AtomicInteger sodiumThreadVoxyRuns = new AtomicInteger();

        List<Thread> workers = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Thread t = new Thread(() -> {
                try {
                    while (running.get()) {
                        waiter.acquireLocalOrHelpVoxy();
                        if (!running.get()) {
                            break;
                        }
                    }
                } catch (InterruptedException ignored) {
                }
            }, "Test-Toggle-Worker-" + i);
            t.start();
            workers.add(t);
        }

        SodiumChunkThreadCoordinator.onBuilderCreated(waiter, workers.size());
        try {
            // Session 1: sharing enabled with 0 dedicated threads
            UnifiedServiceThreadPool pool1 = new UnifiedServiceThreadPool();
            Service s1 = pool1.serviceManager.createServiceNoCleanup(() -> () -> {
                if (Thread.currentThread().getName().startsWith("Test-Toggle-Worker-")) {
                    sodiumThreadVoxyRuns.incrementAndGet();
                }
            }, 100, "S1");
            for (int i = 0; i < 50; i++) {
                s1.execute();
            }
            s1.blockTillEmpty();
            assertTrue(sodiumThreadVoxyRuns.get() > 0);
            s1.shutdown();
            pool1.shutdown();

            // Disable Sodium thread sharing (dontUseSodiumBuilderThreads = true)
            contribute.set(false);
            SodiumChunkThreadCoordinator.onConfigChanged();

            // Session 2: dedicated threads must handle everything when sharing is disabled
            UnifiedServiceThreadPool pool2 = new UnifiedServiceThreadPool();
            pool2.setNumThreads(2);
            int before = sodiumThreadVoxyRuns.get();
            AtomicInteger session2Ran = new AtomicInteger();
            Service s2 = pool2.serviceManager.createServiceNoCleanup(() -> () -> {
                if (Thread.currentThread().getName().startsWith("Test-Toggle-Worker-")) {
                    sodiumThreadVoxyRuns.incrementAndGet();
                }
                session2Ran.incrementAndGet();
            }, 100, "S2");
            for (int i = 0; i < 40; i++) {
                s2.execute();
            }
            s2.blockTillEmpty();
            assertEquals(40, session2Ran.get());
            assertEquals(before, sodiumThreadVoxyRuns.get(), "Sodium threads must not run Voxy jobs when sharing is disabled");
            s2.shutdown();
            pool2.shutdown();
        } finally {
            running.set(false);
            waiter.shutdown(workers.size() + 4);
            SodiumChunkThreadCoordinator.onBuilderShutdown(waiter);
            for (Thread w : workers) {
                w.join(2000);
            }
            SodiumChunkThreadCoordinator.configureCallbacks(null, null);
        }
    }
}
