package me.cortex.voxy.common.thread;

import me.cortex.voxy.common.util.TrackedObject;

import java.util.Arrays;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

//Basiclly acts as a priority based mutlti semaphore
// allows the pooling of multiple threadpools together while prioritizing the work the original was ment for
public class MultiThreadPrioritySemaphore {
    public interface WakeupListener {
        void onPooledRelease(int permits);
    }

    public static final int POOLED_NONE = 0;
    public static final int POOLED_RAN_OR_EMPTY = 1;
    public static final int POOLED_GOT_LOCAL = 2;
    public static final class Block extends TrackedObject {
        private final Semaphore blockSemaphore = new Semaphore(0);//The work pool semaphore
        private final Semaphore localSemaphore = new Semaphore(0);//The local semaphore
        //private final AtomicInteger debt = new AtomicInteger();//the debt of the work pool semphore with respect to the usage
        private final MultiThreadPrioritySemaphore man;

        Block(MultiThreadPrioritySemaphore man) {
            this.man = man;
        }

        public void release(int permits) {
            //release local then block to prevent race conditions
            this.localSemaphore.release(permits);
            this.blockSemaphore.release(permits);
        }

        /*
        public void acquire() {
            this.acquire(true);
        }
        public void acquire(boolean runJob) {//Block until a permit for this block is availbe, other jobs maybe executed while we wait

            //while (true) {
            //    this.blockSemaphore.acquireUninterruptibly();//Block on all
            //    if (this.localSemaphore.tryAcquire()) {//We prioritize locals first
            //        return;
            //    }
            //    if (runJob) {
            //        //It wasnt a local job so run
            //        this.man.tryRun(this);
            //    } else {
            //        this.blockSemaphore.release(1);
            //        Thread.onSpinWait();
            //        Thread.yield();
            //    }
            //}

            //Absolutly no idea if this shitty thing functions correctly... at all, it very much probably doesnt
            while (true) {
                if (runJob) {
                    this.blockSemaphore.acquireUninterruptibly();//Block on all
                    if (this.localSemaphore.tryAcquire()) {//We prioritize locals first
                        return;
                    }
                    if (this.man.tryRun(this)) {//Returns true if it captured a local job
                        break;
                    }
                } else {
                    this.localSemaphore.acquireUninterruptibly();
                    if (!this.blockSemaphore.tryAcquire()) {
                        //This is technicanlly/actually a failure state cause blockSemaphore could have more
                    }
                    break;
                }
            }
        }*/


        public void acquire() {
            this.acquire(true);
        }
        public void acquire(boolean contributeToPool) {
            if (contributeToPool) {
                while (true) {
                    this.blockSemaphore.acquireUninterruptibly();//Block on all
                    if (this.localSemaphore.tryAcquire()) {//We prioritize locals first
                        return;
                    }
                    if (this.man.tryRun(this)) {//Returns true if it captured a local job
                        break;
                    }
                }
            } else {
                this.localSemaphore.acquireUninterruptibly();//We acquire local first
                this.blockSemaphore.tryAcquire();//Try acquire a block, if not its... "fine"
            }
        }



        public void free() {
            this.man.freeBlock(this);
            this.free0();
        }

        public int availablePermits() {
            return this.localSemaphore.availablePermits();
        }

        public boolean tryAcquire() {
            if (this.localSemaphore.availablePermits()==0) return false;//Quick exit
            if (!this.blockSemaphore.tryAcquire()) return false;//There is definatly none
            if (this.localSemaphore.tryAcquire()) {
                //we acquired a proper permit
                return true;
            } else {
                //We must release the other permit as we dont do processing here
                this.blockSemaphore.release(1);
                return false;
            }
        }
    }

    private final Semaphore pooledSemaphore = new Semaphore(0);
    private final IntSupplier executor;

    private volatile Block[] blocks = new Block[0];
    private volatile WakeupListener[] externalWakeups = new WakeupListener[0];
    private volatile boolean isShutdown = false;

    public MultiThreadPrioritySemaphore(IntSupplier executor) {
        this.executor = executor;
    }

    public boolean isShutdown() {
        return this.isShutdown;
    }

    public void shutdown() {
        this.isShutdown = true;
        for (var block : this.blocks) {
            block.blockSemaphore.release(1024);
        }
        for (var listener : this.externalWakeups) {
            listener.onPooledRelease(1024);
        }
    }

    public synchronized void addWakeupListener(WakeupListener listener) {
        if (listener == null) return;
        for (var existing : this.externalWakeups) {
            if (existing == listener) return;
        }
        var next = Arrays.copyOf(this.externalWakeups, this.externalWakeups.length + 1);
        next[next.length - 1] = listener;
        this.externalWakeups = next;
    }

    public synchronized void removeWakeupListener(WakeupListener listener) {
        var cur = this.externalWakeups;
        int idx = -1;
        for (int i = 0; i < cur.length; i++) {
            if (cur[i] == listener) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        var next = new WakeupListener[cur.length - 1];
        System.arraycopy(cur, 0, next, 0, idx);
        System.arraycopy(cur, idx + 1, next, idx, cur.length - idx - 1);
        this.externalWakeups = next;
    }

    public synchronized Block createBlock() {
        var block = new Block(this);
        var blocks = Arrays.copyOf(this.blocks, this.blocks.length+1);
        blocks[blocks.length-1] = block;
        this.blocks = blocks;
        return block;
    }

    private synchronized void freeBlock(Block block) {
        var ob = this.blocks;
        var blocks = new Block[ob.length-1];
        int j = 0;
        for (int i = 0; i <= blocks.length; i++) {
            if (ob[i] != block) {
                blocks[j++] = ob[i];
            }
        }
        if (j != blocks.length) {
            throw new IllegalStateException("Could not find the service in the services array");
        }
        this.blocks = blocks;
    }

    public void pooledRelease(int permits) {
        this.pooledSemaphore.release(permits);
        for (var block : this.blocks) {
            block.blockSemaphore.release(permits);
        }
        for (var listener : this.externalWakeups) {
            listener.onPooledRelease(permits);
        }
    }

    /**
     * Attempts to run one pooled job on an external worker thread while strictly yielding to
     * {@code localSemaphore} if a rate-limiter stalls execution or a local task arrives.
     */
    public int tryRunForExternal(Semaphore localSemaphore, BooleanSupplier keepHelping) throws InterruptedException {
        if (this.isShutdown || !keepHelping.getAsBoolean()) {
            return POOLED_NONE;
        }
        if (!this.pooledSemaphore.tryAcquire()) {
            return POOLED_NONE;
        }
        while (!this.isShutdown && keepHelping.getAsBoolean()) {
            int status = this.executor.getAsInt();
            if (status == 0 || status == 1) {
                return POOLED_RAN_OR_EMPTY;
            }
            try {
                if (localSemaphore.tryAcquire(10, TimeUnit.MILLISECONDS)) {
                    this.pooledRelease(1);
                    return POOLED_GOT_LOCAL;
                }
            } catch (InterruptedException e) {
                this.pooledRelease(1);
                throw e;
            }
        }
        this.pooledRelease(1);
        return POOLED_NONE;
    }

    private boolean tryRun(Block block) {
        if (!this.pooledSemaphore.tryAcquire()) {//No jobs for the unified pool
            return false;
        }
        /*
        for (var otherBlock : this.blocks) {
            if (otherBlock != block) {
                block.debt.incrementAndGet();
            }
        }*/
        //Run the pooled job
        while (!this.isShutdown) {
            int status = this.executor.getAsInt();
            if (status == 0) return false;//We finished pure and true
            if (status == 1) return false;// we didnt run a job because there either wasnt any or no services exist
            if (2 <= status) {//2 and 3 mean failed to find a service that can currently run, but should try again after a delay
                try {
                    if (block.localSemaphore.tryAcquire(10, TimeUnit.MILLISECONDS)) {//Await 10 millis for a local job to come in
                        //We do this confusing thing
                        block.blockSemaphore.tryAcquire();//Try acquire the block that we just got
                        this.pooledRelease(1);//We need to release back into the pool
                        return true;
                    }
                } catch (InterruptedException e) {
                    this.pooledRelease(1);
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        this.pooledRelease(1);
        return false;
    }
}
