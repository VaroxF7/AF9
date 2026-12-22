package me.cortex.voxy.seedgen.voxy;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.seedgen.VoxySeedGen;

/**
 * What SeedGen has stored in a world, kept in a file next to the LODs so the next time the world is opened a fill goes on where it stopped instead of building
 * everything again. One record per way of building ("key": the seed, the settings and mods that decide what stands there); when that changes the tiles are built anew.
 */
public final class FillProgress {
    private static final int VERSION = 1;
    /** records of other keys that are kept, for someone who switches a setting back */
    private static final int KEYS = 4;
    private static final long SAVE_SECONDS = 20;
    private static final Map<WorldEngine, FillProgress> OPEN = new ConcurrentHashMap<>();
    private static final ScheduledExecutorService SAVER = Executors.newSingleThreadScheduledExecutor(work -> {
        Thread thread = new Thread(work, "VoxySeedGen progress saver");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final WorldEngine engine;
    private final Path file;
    private final Map<String, WrittenTiles> records = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, WrittenTiles> eldest) {
            return this.size() > KEYS;
        }
    };
    private final ScheduledFuture<?> task;
    /** what is saved next time: the state of one round ago, so tiles whose blocks are still on their way to the disk are never in the file before them */
    private byte[] waiting;
    private byte[] saved;

    private FillProgress(WorldEngine engine, Path file) {
        this.engine = engine;
        this.file = file;
        this.load();
        this.task = SAVER.scheduleWithFixedDelay(() -> this.save(false), SAVE_SECONDS, SAVE_SECONDS, TimeUnit.SECONDS);
    }

    /** a world's LODs were opened */
    public static void attach(WorldEngine engine, Path file) {
        try {
            OPEN.computeIfAbsent(engine, e -> new FillProgress(e, file));
        } catch (RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen will not remember what it fills in this world", e);
        }
    }

    /** a world's LODs are about to be closed, everything in them is saved */
    public static void detach(WorldEngine engine) {
        FillProgress progress = OPEN.remove(engine);
        if (progress == null) return;
        progress.task.cancel(false);
        progress.save(true);
    }

    /** the tiles stored in the world the way {@code key} describes */
    static WrittenTiles tiles(WorldEngine engine, String key) {
        FillProgress progress = OPEN.get(engine);
        return progress == null ? new WrittenTiles() : progress.record(key);
    }

    /** builds everything again from now on */
    public static void forget() {
        for (FillProgress progress : OPEN.values()) {
            synchronized (progress) {
                progress.records.clear();
            }
        }
    }

    private synchronized WrittenTiles record(String key) {
        WrittenTiles tiles = this.records.get(key);
        if (tiles != null && !this.stillThere(tiles)) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen: the stored LODs of this world were removed, they are built again");
            tiles = null;
        }
        if (tiles == null) this.records.put(key, tiles = new WrittenTiles());
        return tiles;
    }

    /** whether the LODs a record speaks of are in the store: someone may have deleted them and left the record */
    private boolean stillThere(WrittenTiles tiles) {
        int[] looked = new int[2];
        tiles.some(32, (tileX, tileZ, level) -> {
            looked[0]++;
            // a section of the coarsest level is 512 blocks wide, 4 x 4 tiles
            for (int y = -1; y <= 1; y++) {
                WorldSection section = this.engine.acquireIfExists(4, Math.floorDiv(tileX, 4), y, Math.floorDiv(tileZ, 4));
                if (section == null) continue;
                section.release();
                looked[1]++;
                return;
            }
        });
        return looked[1] * 2 >= looked[0];
    }

    private void load() {
        if (!Files.isRegularFile(this.file)) return;
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(Files.newInputStream(this.file)))) {
            if (in.readInt() != VERSION) return;
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                String key = in.readUTF();
                this.records.put(key, WrittenTiles.read(in));
            }
        } catch (IOException | RuntimeException e) {
            this.records.clear();
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read {}, the far terrain of this world is built again: {}", this.file, e.toString());
        }
    }

    private synchronized void save(boolean closing) {
        try {
            byte[] now = this.bytes();
            byte[] due = closing ? now : this.waiting;
            this.waiting = now;
            if (due == null || java.util.Arrays.equals(due, this.saved)) return;
            Files.createDirectories(this.file.getParent());
            Path fresh = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.write(fresh, due);
            Files.move(fresh, this.file, StandardCopyOption.REPLACE_EXISTING);
            this.saved = due;
        } catch (IOException | RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not save {}: {}", this.file, e.toString());
        }
    }

    private byte[] bytes() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeInt(VERSION);
            var filled = this.records.entrySet().stream().filter(e -> !e.getValue().isEmpty()).toList();
            out.writeInt(filled.size());
            for (var entry : filled) {
                out.writeUTF(entry.getKey());
                entry.getValue().write(out);
            }
        }
        return bytes.toByteArray();
    }
}
