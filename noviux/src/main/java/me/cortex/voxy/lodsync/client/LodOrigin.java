package me.cortex.voxy.lodsync.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.lodsync.LodIndex;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Where the sections of one client LOD store came from, kept from the moment the store opens (not from when the server sync starts), so the
 * server's copy can never replace real LODs. {@code real}: a real chunk of this game changed the section (any writer that is neither SeedGen
 * nor the sync thread). {@code legacy}: sections already in the store before origins were tracked; their origin is unknown, so they count as
 * protected but are never uploaded. Saved every few seconds while it changes and when the store closes, so a crash loses almost nothing.
 */
public final class LodOrigin {
    /** the name of the sync thread: its writes are the server's data, not real chunks of this game */
    static final String SYNC_THREAD = "Noviux LOD sync client";

    private static final Map<WorldEngine, LodOrigin> ALL = new ConcurrentHashMap<>();
    private static final ScheduledExecutorService SAVER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Noviux LOD origin saver");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private final WorldEngine engine;
    private final Path file;
    private final LongOpenHashSet real = new LongOpenHashSet();
    private final LongOpenHashSet legacy = new LongOpenHashSet();
    private boolean dirty;
    private final WorldEngine.ISectionChangeCallback listener;
    private final java.util.concurrent.ScheduledFuture<?> task;

    private LodOrigin(WorldEngine engine, Path file) {
        this.engine = engine;
        this.file = file;
        LodIndex present = LodIndex.build(engine, null);
        if (!this.load()) {
            // nothing saved, or unreadable: what is in the store now has an unknown origin
            this.real.clear();
            this.legacy.clear();
            for (long id : present.ids()) this.legacy.add(id);
            this.dirty = true;
        }
        this.listener = (section, flags, neighbours) -> {
            if ((flags & WorldEngine.UPDATE_TYPE_STAND_IN) != 0) return;
            String thread = Thread.currentThread().getName();
            // SeedGen and the sync write what is not from a real chunk; anything else (client ingest, its mip updates) is real
            if (thread.startsWith("VoxySeedGen") || thread.equals(SYNC_THREAD)) return;
            synchronized (this) {
                if (this.real.add(section.key)) this.dirty = true;
            }
        };
        engine.addChangeListener(this.listener);
        this.task = SAVER.scheduleWithFixedDelay(this::save, 15, 15, TimeUnit.SECONDS);
    }

    /** a client store opened */
    public static void attach(WorldEngine engine, Path file) {
        try {
            ALL.computeIfAbsent(engine, e -> new LodOrigin(e, file));
        } catch (Throwable t) {
            Logger.error("Noviux LOD origin tracking could not start, the server sync keeps no local section", t);
        }
    }

    /** a client store is about to close */
    public static void detach(WorldEngine engine) {
        LodOrigin origin = ALL.remove(engine);
        if (origin == null) return;
        origin.task.cancel(false);
        engine.removeChangeListener(origin.listener);
        origin.save();
    }

    /** null when this store is not tracked (the sync then takes nothing that is already there) */
    static LodOrigin of(WorldEngine engine) {
        return ALL.get(engine);
    }

    /** local LODs the server's copy must never replace: real ones, and old ones whose origin is unknown */
    synchronized boolean keeps(long id) {
        return this.real.contains(id) || this.legacy.contains(id);
    }

    synchronized boolean isReal(long id) {
        return this.real.contains(id);
    }

    /** true when the section is known to hold no real chunk: SeedGen or the server's copy made it, and nothing real changed it since */
    public static boolean madeUp(WorldEngine engine, long id) {
        LodOrigin origin = ALL.get(engine);
        return origin != null && !origin.keeps(id);
    }

    private boolean load() {
        if (!Files.isRegularFile(this.file)) return false;
        try (var in = new DataInputStream(new InflaterInputStream(Files.newInputStream(this.file)))) {
            if (in.readInt() != 1) return false;
            int n = in.readInt();
            for (int i = 0; i < n; i++) this.real.add(in.readLong());
            n = in.readInt();
            for (int i = 0; i < n; i++) this.legacy.add(in.readLong());
            return true;
        } catch (Exception e) {
            Logger.warn("Noviux LOD origin: could not read " + this.file + ", everything in the store counts as kept", e);
            return false;
        }
    }

    void save() {
        long[] r, l;
        synchronized (this) {
            if (!this.dirty) return;
            this.dirty = false;
            r = this.real.toLongArray();
            l = this.legacy.toLongArray();
        }
        try {
            Files.createDirectories(this.file.getParent());
            Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            try (var out = new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(1);
                out.writeInt(r.length);
                for (long id : r) out.writeLong(id);
                out.writeInt(l.length);
                for (long id : l) out.writeLong(id);
            }
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            synchronized (this) {
                this.dirty = true;
            }
            Logger.warn("Noviux LOD origin: could not save " + this.file, e);
        }
    }
}
