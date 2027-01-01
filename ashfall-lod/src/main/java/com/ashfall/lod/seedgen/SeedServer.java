package com.ashfall.lod.seedgen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;

import com.ashfall.lod.render.LodClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** SeedGen on somebody else's server: the seed the player typed for it, and the {@link SeedWorld} made from that. Client thread only. */
final class SeedServer {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen");
    private static final String FILE = "seed.txt";

    /** Whatever is open belongs to this connection. */
    private final ClientPacketListener connection;
    private final Path file;
    private OptionalLong seed;
    private CompletableFuture<SeedWorld> opening;
    private String error;
    private boolean used;

    SeedServer(Minecraft minecraft) {
        connection = minecraft.getConnection();
        file = LodClient.serverDirectory(minecraft).resolve(FILE);
        seed = OptionalLong.empty();
        try {
            if (Files.exists(file)) {
                seed = OptionalLong.of(Long.parseLong(Files.readString(file).trim()));
            }
        } catch (IOException | NumberFormatException e) {
            LOGGER.warn("Cannot read the seed of this server from {}", file, e);
        }
    }

    /** True once for every seed set. */
    boolean isFirstUse() {
        boolean first = !used;
        used = true;
        return first;
    }

    boolean isFor(Minecraft minecraft) {
        return connection == minecraft.getConnection();
    }

    OptionalLong seed() {
        return seed;
    }

    /** Remembers the seed for the next visits. Call {@link #close} before. */
    void setSeed(long value) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, Long.toString(value));
        error = null;
        used = false;
        seed = OptionalLong.of(value);
    }

    /** The generator level of the dimension the player is in, or null while there is none. Starts making it when asked first. */
    ServerLevel level(Minecraft minecraft) {
        if (seed.isEmpty() || error != null || minecraft.level == null) {
            return null;
        }
        if (opening == null) {
            LOGGER.info("SeedGen reads the world generation of all mods for this server");
            long start = System.nanoTime();
            opening = SeedWorld.open(seed.getAsLong(), minecraft);
            opening.whenComplete((world, failure) -> {
                if (failure == null) {
                    LOGGER.info("SeedGen has the generator of this server after {} ms", (System.nanoTime() - start) / 1_000_000);
                }
            });
        }
        if (!opening.isDone()) {
            return null;
        }
        if (opening.isCompletedExceptionally()) {
            Throwable failure = opening.exceptionNow();
            error = "the world generation of the mods here could not be read, see the log: " + failure;
            LOGGER.error("SeedGen cannot make the generator of this server", failure);
            return null;
        }
        return opening.join().levelIfReady(minecraft.level.dimension());
    }

    String describe() {
        if (error != null) {
            return error;
        }
        return seed.isEmpty() ? "needs the seed of this server, set it once with /seedgen seed <seed> (operators see it with /seed)"
                : "reading the world generation of the mods for this server";
    }

    /** Lets go of the world in the background, once no thread builds from it. */
    void close(Runnable waitForWorkers) {
        CompletableFuture<SeedWorld> old = opening;
        opening = null;
        if (old == null) {
            return;
        }
        old.whenComplete((world, failure) -> {
            if (world != null) {
                Thread closer = new Thread(() -> {
                    waitForWorkers.run();
                    world.dispose();
                }, "ashfall-seedgen-close");
                closer.setDaemon(true);
                closer.start();
            }
        });
    }
}
