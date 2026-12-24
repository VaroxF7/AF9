package me.cortex.voxy.seedgen.terrain;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * The save folder of SeedGen's stand-in world: an empty one in the system's folder for temporary files, deleted when the game closes. World generation of some mods
 * keeps files next to the world (Streams Reflowing its river network), and the folder of the world being played must not be written to.
 */
final class ScratchFolder {
    private static final List<ScratchFolder> OPEN = new ArrayList<>();
    /** where Streams Reflowing notes, once per world, the settings the world was made with */
    private static final String PINNED = "streamsreflowing";
    private static final long LARGEST_PIN = 1L << 16;

    private final Path root;
    private final LevelStorageSource.LevelStorageAccess access;

    private ScratchFolder(Path root, LevelStorageSource.LevelStorageAccess access) {
        this.root = root;
        this.access = access;
    }

    static LevelStorageSource.LevelStorageAccess open(long seed) throws IOException {
        Path root = Files.createTempDirectory("noviux-seedgen");
        ScratchFolder folder = new ScratchFolder(root, LevelStorageSource.createDefault(root).createAccess("world"));
        synchronized (OPEN) {
            if (OPEN.isEmpty()) {
                Runtime.getRuntime().addShutdownHook(new Thread(ScratchFolder::deleteAll, "SeedGen scratch folders"));
                removeLeftovers(root);
            }
            OPEN.add(folder);
        }
        copyPins(seed, folder.access.getLevelPath(LevelResource.ROOT));
        return folder.access;
    }

    /** folders of runs that crashed (the shutdown hook did not run) stay in the temporary folder; those untouched for a day are removed */
    private static void removeLeftovers(Path current) {
        try (Stream<Path> dirs = Files.list(current.getParent())) {
            long limit = System.currentTimeMillis() - 24L * 3600 * 1000;
            for (Path dir : dirs.filter(d -> d.getFileName().toString().startsWith("noviux-seedgen") && !d.equals(current) && Files.isDirectory(d)).toList()) {
                try {
                    if (Files.getLastModifiedTime(dir).toMillis() > limit) continue;
                    try (Stream<Path> files = Files.walk(dir)) {
                        for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
                    }
                } catch (IOException | RuntimeException e) {
                    // in use or not ours to delete: left alone
                }
            }
        } catch (IOException | RuntimeException e) {
            // the temporary folder cannot be listed: nothing to clean
        }
    }

    /** in singleplayer the world's own notes are at hand: with them the rivers are the ones of this world even when a setting was changed since it was made */
    private static void copyPins(long seed, Path to) {
        MinecraftServer running = ServerLifecycleHooks.getCurrentServer();
        if (running == null || running.getWorldData().worldGenOptions().seed() != seed) return;
        Path world = running.getWorldPath(LevelResource.ROOT);
        Path from = world.resolve(PINNED);
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".pin")).toList()) {
                if (Files.size(file) > LARGEST_PIN) continue;
                Path copy = to.resolve(world.relativize(file).toString());
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read what the world notes about its rivers ({}), the current settings are used", e.toString());
        }
    }

    private static void deleteAll() {
        synchronized (OPEN) {
            for (ScratchFolder folder : OPEN) {
                try {
                    folder.access.close();
                } catch (IOException | RuntimeException e) {
                    // its lock file stays, and so does the folder
                }
                try (Stream<Path> files = Files.walk(folder.root)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
                } catch (IOException | RuntimeException e) {
                    // a file is still in use; the system clears its temporary files
                }
            }
        }
    }
}
