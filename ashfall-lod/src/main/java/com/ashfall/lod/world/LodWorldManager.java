package com.ashfall.lod.world;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Opens and closes the {@link LodWorld} of the dimension the player is in.
 *
 * <p>All database work of opening, saving and closing runs on one thread in order, so going back into a world waits for
 * its previous database to be closed.
 */
public final class LodWorldManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/worlds");
    private static final long SAVE_INTERVAL_SECONDS = 5;

    private static final ScheduledExecutorService DISK = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "Ashfall LOD disk");
        thread.setDaemon(true);
        return thread;
    });
    private static volatile @Nullable LodWorld active;
    /** Counts the changes of world, so that a slow opening does not bring back a world the player already left. */
    private static volatile int generation;

    static {
        DISK.scheduleWithFixedDelay(() -> {
            LodWorld world = active;
            if (world != null) {
                try {
                    world.save();
                } catch (Throwable t) {
                    LOGGER.error("Saving the LOD failed", t);
                }
            }
        }, SAVE_INTERVAL_SECONDS, SAVE_INTERVAL_SECONDS, TimeUnit.SECONDS);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> closeAndWait(20), "Ashfall LOD shutdown"));
    }

    private LodWorldManager() {}

    /** @return the LOD of the dimension the client is in, or {@code null} while there is none */
    public static @Nullable LodWorld active() {
        return active;
    }

    /** Closes the current world and opens another one in the background. {@link #active()} is null until it is ready. */
    public static synchronized void open(String dimensionId, int minY, boolean skyLight, Path directory, int writeBufferMb,
            LodWorkers workers, long memoryLimit) {
        close();
        int mine = generation;
        DISK.execute(() -> {
            if (mine != generation) {
                return;
            }
            try {
                LodWorld world = new LodWorld(dimensionId, minY, skyLight, directory, writeBufferMb, workers, memoryLimit);
                synchronized (LodWorldManager.class) {
                    if (mine == generation) {
                        active = world;
                        LOGGER.info("LOD of {} opened: {}", dimensionId, directory);
                        return;
                    }
                }
                world.close();
            } catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
                LOGGER.error("Cannot open the LOD of {} in {}, no LODs are shown there", dimensionId, directory, e);
            }
        });
    }

    /** Closes the current world in the background. */
    public static synchronized CompletableFuture<Void> close() {
        generation++;
        LodWorld world = active;
        active = null;
        CompletableFuture<Void> done = new CompletableFuture<>();
        DISK.execute(() -> {
            try {
                if (world != null) {
                    world.close();
                }
            } catch (RuntimeException e) {
                LOGGER.error("Closing the LOD of {} failed", world.dimensionId(), e);
            } finally {
                done.complete(null);
            }
        });
        return done;
    }

    /** Closes the current world and waits, so that the save folder is free to be deleted or opened again. */
    public static void closeAndWait(int seconds) {
        try {
            close().get(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOGGER.warn("The LOD database is still being saved", e);
        }
    }
}
