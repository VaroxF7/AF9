package me.cortex.voxy.common.thread;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Coordinates Embeddium {@code ChunkBuilder} worker queues with Voxy's active
 * {@link UnifiedServiceThreadPool} across world loads, renderer reloads, and config toggles.
 */
public final class SodiumChunkThreadCoordinator {
    private static final class Entry {
        final SodiumQueueWaiter waiter;
        final int workerThreads;

        Entry(SodiumQueueWaiter waiter, int workerThreads) {
            this.waiter = waiter;
            this.workerThreads = workerThreads;
        }
    }

    private static final List<Entry> ACTIVE_BUILDERS = new CopyOnWriteArrayList<>();
    private static volatile MultiThreadPrioritySemaphore activePool;
    private static volatile BooleanSupplier contributeSupplier = () -> true;
    private static volatile Runnable topologyChangeCallback = () -> {};

    private SodiumChunkThreadCoordinator() {}

    public static void configureCallbacks(BooleanSupplier shouldContribute, Runnable onTopologyChanged) {
        contributeSupplier = shouldContribute != null ? shouldContribute : () -> true;
        topologyChangeCallback = onTopologyChanged != null ? onTopologyChanged : () -> {};
        setContributeToPool(contributeSupplier.getAsBoolean());
    }

    public static void onBuilderCreated(SodiumQueueWaiter waiter, int workerThreads) {
        if (waiter == null) {
            return;
        }
        waiter.setWorkerCount(workerThreads);
        ACTIVE_BUILDERS.removeIf(e -> e.waiter == waiter);
        ACTIVE_BUILDERS.add(new Entry(waiter, Math.max(0, workerThreads)));

        MultiThreadPrioritySemaphore pool = activePool;
        if (pool != null && !pool.isShutdown()) {
            waiter.attachPool(pool, contributeSupplier.getAsBoolean());
        }
        topologyChangeCallback.run();
    }

    public static void onBuilderShutdown(SodiumQueueWaiter waiter) {
        if (waiter == null) {
            return;
        }
        ACTIVE_BUILDERS.removeIf(e -> e.waiter == waiter);
        waiter.detachPool(null);
        topologyChangeCallback.run();
    }

    public static void onVoxyPoolStarted(MultiThreadPrioritySemaphore pool) {
        activePool = pool;
        boolean contribute = contributeSupplier.getAsBoolean();
        for (Entry e : ACTIVE_BUILDERS) {
            e.waiter.attachPool(pool, contribute);
        }
    }

    public static void onVoxyPoolShutdown(MultiThreadPrioritySemaphore pool) {
        if (activePool == pool) {
            activePool = null;
        }
        for (Entry e : ACTIVE_BUILDERS) {
            e.waiter.detachPool(pool);
        }
    }

    public static void setContributeToPool(boolean contribute) {
        for (Entry e : ACTIVE_BUILDERS) {
            e.waiter.setContributeToPool(contribute);
        }
    }

    public static void onConfigChanged() {
        setContributeToPool(contributeSupplier.getAsBoolean());
        topologyChangeCallback.run();
    }

    public static int getActiveWorkerCount() {
        int sum = 0;
        for (Entry e : ACTIVE_BUILDERS) {
            sum += e.workerThreads;
        }
        return sum;
    }

    public static boolean hasActiveWorkers() {
        return getActiveWorkerCount() > 0;
    }
}
