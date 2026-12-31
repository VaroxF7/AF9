package com.ashfall.lod.world;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Background threads of the LOD: one queue for incoming chunk data, one for meshes ordered by importance.
 *
 * <p>Half of the threads look at the meshes first and the other half at the data first, so a flood of new chunks never
 * stops the picture from updating and the other way round.
 */
public final class LodWorkers implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/workers");

    private record MeshTask(double priority, long order, Runnable work) implements Comparable<MeshTask> {
        @Override
        public int compareTo(MeshTask other) {
            int byPriority = Double.compare(priority, other.priority);
            return byPriority != 0 ? byPriority : Long.compare(order, other.order);
        }
    }

    private final ConcurrentLinkedQueue<Runnable> data = new ConcurrentLinkedQueue<>();
    private final PriorityBlockingQueue<MeshTask> meshes = new PriorityBlockingQueue<>();
    private final Semaphore available = new Semaphore(0);
    private final AtomicInteger dataWaiting = new AtomicInteger();
    private final AtomicLong order = new AtomicLong();
    private final Thread[] threads;
    private volatile boolean stopped;

    public LodWorkers(int count) {
        threads = new Thread[Math.max(2, count)];
        for (int i = 0; i < threads.length; i++) {
            boolean meshFirst = (i & 1) == 1;
            Thread thread = new Thread(() -> run(meshFirst), "Ashfall LOD worker " + (i + 1));
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            threads[i] = thread;
            thread.start();
        }
    }

    public int threadCount() {
        return threads.length;
    }

    public void submitData(Runnable work) {
        dataWaiting.incrementAndGet();
        data.add(work);
        available.release();
    }

    /** @param priority smaller runs earlier */
    public void submitMesh(double priority, Runnable work) {
        meshes.add(new MeshTask(priority, order.getAndIncrement(), work));
        available.release();
    }

    public int dataWaiting() {
        return dataWaiting.get();
    }

    private Runnable next(boolean meshFirst) {
        if (meshFirst) {
            MeshTask mesh = meshes.poll();
            if (mesh != null) {
                return mesh.work;
            }
        }
        Runnable work = data.poll();
        if (work != null) {
            dataWaiting.decrementAndGet();
            return work;
        }
        MeshTask mesh = meshes.poll();
        return mesh != null ? mesh.work : null;
    }

    private void run(boolean meshFirst) {
        while (!stopped) {
            try {
                available.acquire();
            } catch (InterruptedException e) {
                return;
            }
            Runnable work = next(meshFirst);
            if (work == null) {
                continue;
            }
            try {
                work.run();
            } catch (Throwable t) {
                LOGGER.error("LOD background task failed", t);
            }
        }
    }

    @Override
    public void close() {
        stopped = true;
        for (Thread thread : threads) {
            thread.interrupt();
        }
    }
}
