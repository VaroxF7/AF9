package me.cortex.voxy.common.thread;

import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;

/**
 * Priority semaphore adapter bound to an Embeddium/Sodium {@code ChunkJobQueue}.
 * Local chunk-mesh jobs always take strict priority; when the local queue is empty and
 * sharing is enabled, waiting worker threads help drain Voxy's {@link MultiThreadPrioritySemaphore}.
 */
public final class SodiumQueueWaiter implements MultiThreadPrioritySemaphore.WakeupListener {
    /** Any {@code ChunkJobQueue} exposes this on its instance via mixin. */
    public interface Holder {
        SodiumQueueWaiter voxy$getWaiter();
    }

    private final Semaphore localSemaphore;
    private final BooleanSupplier isRunning;
    private final Semaphore wakeupSemaphore = new Semaphore(0);

    private volatile MultiThreadPrioritySemaphore attachedPool;
    private volatile boolean contributeToPool;
    private volatile int maxWakeupPermits = 64;

    public SodiumQueueWaiter(Semaphore localSemaphore, BooleanSupplier isRunning) {
        this.localSemaphore = localSemaphore;
        this.isRunning = isRunning;
    }

    public void setWorkerCount(int workerCount) {
        this.maxWakeupPermits = Math.max(64, workerCount * 4);
    }

    public void releaseLocal(int permits) {
        this.localSemaphore.release(permits);
        this.releaseWakeupBounded(permits);
    }

    public void acquireLocalOrHelpVoxy() throws InterruptedException {
        while (this.isRunning.getAsBoolean()) {
            // 1. Always prioritize local Sodium chunk meshing jobs
            if (this.localSemaphore.tryAcquire()) {
                this.wakeupSemaphore.tryAcquire();
                return;
            }

            // 2. Help Voxy's service pool if attached and sharing is enabled
            MultiThreadPrioritySemaphore pool = this.attachedPool;
            if (pool != null && this.contributeToPool && !pool.isShutdown()) {
                int res = pool.tryRunForExternal(
                        this.localSemaphore,
                        () -> this.isRunning.getAsBoolean()
                                && this.contributeToPool
                                && this.attachedPool == pool
                                && !pool.isShutdown()
                );
                if (res == MultiThreadPrioritySemaphore.POOLED_GOT_LOCAL) {
                    this.wakeupSemaphore.tryAcquire();
                    return;
                }
                if (res == MultiThreadPrioritySemaphore.POOLED_RAN_OR_EMPTY) {
                    continue;
                }
            }

            // 3. Re-check local before blocking so no local release between checks is missed
            if (this.localSemaphore.tryAcquire()) {
                this.wakeupSemaphore.tryAcquire();
                return;
            }

            this.wakeupSemaphore.acquire();
        }
    }

    public void shutdown(int permits) {
        this.detachPool(this.attachedPool);
        this.localSemaphore.release(permits);
        this.wakeupSemaphore.release(Math.max(permits, this.maxWakeupPermits));
    }

    void attachPool(MultiThreadPrioritySemaphore pool, boolean contribute) {
        this.contributeToPool = contribute;
        MultiThreadPrioritySemaphore prev = this.attachedPool;
        if (prev != null && prev != pool) {
            prev.removeWakeupListener(this);
        }
        if (pool == null || pool.isShutdown()) {
            this.attachedPool = null;
            return;
        }
        this.attachedPool = pool;
        pool.addWakeupListener(this);
        this.wake();
    }

    void detachPool(MultiThreadPrioritySemaphore expected) {
        if (expected == null || this.attachedPool == expected) {
            MultiThreadPrioritySemaphore prev = this.attachedPool;
            this.attachedPool = null;
            if (prev != null) {
                prev.removeWakeupListener(this);
            }
            this.wake();
        }
    }

    void setContributeToPool(boolean contribute) {
        this.contributeToPool = contribute;
        this.wake();
    }

    public void wake() {
        this.wakeupSemaphore.release(this.maxWakeupPermits);
    }

    @Override
    public void onPooledRelease(int permits) {
        if (this.contributeToPool && this.attachedPool != null && this.isRunning.getAsBoolean()) {
            this.releaseWakeupBounded(permits);
        }
    }

    private void releaseWakeupBounded(int permits) {
        if (permits <= 0) {
            return;
        }
        int cap = this.maxWakeupPermits;
        int avail = this.wakeupSemaphore.availablePermits();
        if (avail < cap) {
            this.wakeupSemaphore.release(Math.min(permits, cap));
        }
    }
}
