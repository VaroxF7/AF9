package com.ashfall.lod.seedgen;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import net.minecraft.TracingExecutor;

/**
 * A thread of SeedGen, with the lowest priority.
 *
 * <p>The game's generator hands its slow steps to the worker pool that also builds real chunks and chunk meshes. On these threads the work
 * stays where it is ({@code UtilMixin}), so that SeedGen never makes the game itself wait and uses exactly as many threads as it was given.
 */
public final class SeedThread extends Thread {

    /** Runs everything at once on the calling thread. */
    public static final TracingExecutor DIRECT = new TracingExecutor(new AbstractExecutorService() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    });

    SeedThread(Runnable work, String name) {
        super(work, name);
        setDaemon(true);
        setPriority(MIN_PRIORITY);
    }
}
