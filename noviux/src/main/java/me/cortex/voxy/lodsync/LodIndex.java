package me.cortex.voxy.lodsync;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Which LOD sections one store has, grouped by 512 x 512 block region, each with a version that goes up whenever the section changes. The server
 * keeps one per dimension and sends a region's list to a client, which then asks for the sections whose version it does not have yet. Versions
 * are saved next to the store so a restarted server does not make every client download everything again.
 */
public final class LodIndex {
    private final Long2IntOpenHashMap versions = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> regions = new Long2ObjectOpenHashMap<>();
    private int counter = 1;
    private boolean dirty;

    public synchronized boolean has(long id) {
        return this.versions.containsKey(id);
    }

    /** every section id this index holds */
    public synchronized long[] ids() {
        return this.versions.keySet().toLongArray();
    }

    public synchronized int version(long id) {
        return this.versions.get(id);
    }

    public synchronized int size() {
        return this.versions.size();
    }

    /** the section changed (or appeared): it gets a new version; returns that version */
    public synchronized int bump(long id) {
        int v = ++this.counter;
        if (this.versions.put(id, v) == 0) {
            this.regions.computeIfAbsent(SectionCodec.regionOf(id), k -> new LongOpenHashSet()).add(id);
        }
        this.dirty = true;
        return v;
    }

    /** a section found in the store with no saved version */
    private void addExisting(long id) {
        if (this.versions.containsKey(id)) return;
        this.versions.put(id, 1);
        this.regions.computeIfAbsent(SectionCodec.regionOf(id), k -> new LongOpenHashSet()).add(id);
        this.dirty = true;
    }

    /** ids and versions of one region, as two parallel arrays */
    public synchronized Region region(long regionKey) {
        LongOpenHashSet ids = this.regions.get(regionKey);
        if (ids == null || ids.isEmpty()) return new Region(new long[0], new int[0]);
        long[] out = ids.toLongArray();
        int[] vs = new int[out.length];
        for (int i = 0; i < out.length; i++) vs[i] = this.versions.get(out[i]);
        return new Region(out, vs);
    }

    public record Region(long[] ids, int[] versions) {}

    /** loads saved versions, then adds every section the store has (built once per server start, off the server thread) */
    public static LodIndex build(WorldEngine engine, Path file) {
        LodIndex index = new LodIndex();
        index.load(file);
        long start = System.nanoTime();
        LongOpenHashSet present = new LongOpenHashSet();
        engine.storage.iteratePositions(-1, present::add);
        synchronized (index) {
            // drop versions of sections the store no longer has
            index.versions.keySet().removeIf(id -> !present.contains(id));
            index.regions.clear();
            for (long id : index.versions.keySet()) {
                index.regions.computeIfAbsent(SectionCodec.regionOf(id), k -> new LongOpenHashSet()).add(id);
            }
            present.forEach(index::addExisting);
        }
        Logger.info("Noviux LOD sync: indexed " + present.size() + " LOD sections in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        return index;
    }

    private void load(Path file) {
        if (file == null || !Files.isRegularFile(file)) return;
        try (var in = new DataInputStream(new InflaterInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != 1) return;
            this.counter = in.readInt();
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                long id = in.readLong();
                int v = in.readInt();
                this.versions.put(id, v);
            }
        } catch (IOException e) {
            Logger.warn("Noviux LOD sync: could not read " + file + ", versions start over", e);
            this.versions.clear();
        }
    }

    public void save(Path file) {
        if (file == null) return;
        long[] ids;
        int[] vs;
        int counter;
        synchronized (this) {
            if (!this.dirty) return;
            this.dirty = false;
            ids = this.versions.keySet().toLongArray();
            vs = new int[ids.length];
            for (int i = 0; i < ids.length; i++) vs[i] = this.versions.get(ids[i]);
            counter = this.counter;
        }
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (var out = new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(1);
                out.writeInt(counter);
                out.writeInt(ids.length);
                for (int i = 0; i < ids.length; i++) {
                    out.writeLong(ids[i]);
                    out.writeInt(vs[i]);
                }
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Logger.warn("Noviux LOD sync: could not save " + file, e);
        }
    }
}
