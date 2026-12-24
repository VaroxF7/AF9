package me.cortex.voxy.forge.mapsync;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongArrays;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Feeds the LOD terrain into the installed map mods (FTB Chunks, JourneyMap) so the maps show what the LODs show, without walking there. Purely
 * client side and cosmetic: it reads the LOD store on one background thread, builds stand-in chunks ({@link LodChunkBuilder}) and lets each map mod
 * draw them with its own renderer. Chunks the map mod already has from a real visit are never replaced, and a chunk is redone only when finer LOD
 * data for it appears. Progress is saved per world and map mod under config of the game folder (noviux/mapsync), /voxy mapsync reset forgets it.
 */
public final class MapSync {
    private MapSync() {}

    private static final byte UNDONE = 100;
    private static List<MapTarget> targets;
    private static volatile Session session;
    private static int joinTicks;
    private static ClientLevel lastLevel;
    private static volatile String status = "idle";

    public static String status() {
        return status;
    }

    private static synchronized List<MapTarget> targets() {
        if (targets == null) {
            List<MapTarget> l = new ArrayList<>();
            MapTarget t = FtbChunksTarget.tryCreate();
            if (t != null) l.add(t);
            t = JourneyMapTarget.tryCreate();
            if (t != null) l.add(t);
            targets = l;
            Logger.info("noviux mapsync: map mods found: " + (l.isEmpty() ? "none" : l.stream().map(MapTarget::id).toList()));
        }
        return targets;
    }

    /** client tick (END phase) */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Session s = session;
        if (!VoxyConfig.CONFIG.mapSync || level == null || mc.player == null) {
            if (s != null) stop();
            lastLevel = null;
            if (!VoxyConfig.CONFIG.mapSync) status = "off";
            return;
        }
        if (level != lastLevel) {
            lastLevel = level;
            joinTicks = 0;
            if (s != null) stop();
            s = null;
        }
        if (s == null) {
            //let the world and the LOD store settle before the first sweep
            if (++joinTicks < 200) return;
            VoxyInstance voxy = VoxyCommon.getInstance();
            if (voxy == null || !voxy.isRunning() || targets().isEmpty()) {
                if (targets().isEmpty()) status = "no map mod (FTB Chunks / JourneyMap) found";
                return;
            }
            WorldIdentifier id = WorldIdentifier.of(level);
            if (id == null) return;
            s = new Session(voxy, id, level, targets(), mc.player.getBlockX() >> 4, mc.player.getBlockZ() >> 4);
            session = s;
            s.start();
        }
        s.pump();
    }

    public static void stop() {
        Session s = session;
        session = null;
        if (s != null) s.end();
    }

    /** forget which chunks were already given to the map mods (they are all given again) */
    public static String reset() {
        stop();
        lastLevel = null;
        int n = 0;
        try {
            Path dir = dir();
            if (Files.isDirectory(dir)) {
                try (var st = Files.list(dir)) {
                    for (Path p : (Iterable<Path>) st::iterator) {
                        if (p.getFileName().toString().endsWith(".bin") && Files.deleteIfExists(p)) n++;
                    }
                }
            }
        } catch (IOException e) {
            return "Could not clear the map sync progress: " + e.getMessage();
        }
        return "Map sync progress cleared (" + n + " files). Every LOD chunk is given to the map mods again.";
    }

    private static Path dir() {
        return FMLPaths.GAMEDIR.get().resolve("noviux").resolve("mapsync");
    }

    private static final class Job {
        final MapTarget target;
        final LevelChunk chunk;
        Job(MapTarget t, LevelChunk c) { target = t; chunk = c; }
    }

    private static final class Session {
        final VoxyInstance voxy;
        final WorldIdentifier world;
        final ClientLevel level;
        final List<MapTarget> targets;
        final int startCx, startCz;
        final Thread thread;
        volatile boolean stop;
        final ConcurrentLinkedQueue<Job> clientJobs = new ConcurrentLinkedQueue<>();
        final AtomicInteger clientQueued = new AtomicInteger();
        /** section columns whose LOD data changed (packed), deduped */
        final Set<Long> changed = ConcurrentHashMap.newKeySet();
        /** per target: map region (32x32 chunks) -> one byte per chunk (the finest level given, UNDONE = not yet): 1 KB per region instead of ~10 bytes per chunk in a hash map */
        final Long2ObjectOpenHashMap<byte[]>[] done;
        WorldEngine engine;
        WorldEngine.ISectionChangeCallback listener;
        int processed, skippedReal, handled;
        long totalChunks;
        long lastSave = System.currentTimeMillis();

        @SuppressWarnings("unchecked")
        Session(VoxyInstance voxy, WorldIdentifier world, ClientLevel level, List<MapTarget> targets, int cx, int cz) {
            this.voxy = voxy;
            this.world = world;
            this.level = level;
            this.targets = targets;
            this.startCx = cx;
            this.startCz = cz;
            this.done = new Long2ObjectOpenHashMap[targets.size()];
            for (int i = 0; i < done.length; i++) done[i] = new Long2ObjectOpenHashMap<>();
            this.thread = new Thread(this::run, "Noviux-MapSync");
            this.thread.setDaemon(true);
            this.thread.setPriority(Thread.NORM_PRIORITY - 1);
        }

        void start() {
            thread.start();
        }

        void end() {
            stop = true;
            thread.interrupt();
        }

        /** client thread: gives queued chunks to the map mods that must be fed from here */
        void pump() {
            for (int i = 0; i < 8; i++) {
                Job j = clientJobs.poll();
                if (j == null) return;
                clientQueued.decrementAndGet();
                j.target.submit(level, j.chunk);
            }
        }

        File file(int t) {
            return dir().resolve(Long.toHexString(world.getLongHash()) + "-" + targets.get(t).id() + ".bin").toFile();
        }

        static long rkey(int cx, int cz) {
            return ((long) (cx >> 5) << 32) | ((cz >> 5) & 0xFFFFFFFFL);
        }

        static int rindex(int cx, int cz) {
            return (cz & 31) << 5 | (cx & 31);
        }

        byte get(int t, int cx, int cz) {
            byte[] r = done[t].get(rkey(cx, cz));
            return r == null ? UNDONE : r[rindex(cx, cz)];
        }

        void put(int t, int cx, int cz, byte v) {
            long k = rkey(cx, cz);
            byte[] r = done[t].get(k);
            if (r == null) {
                r = new byte[1024];
                java.util.Arrays.fill(r, UNDONE);
                done[t].put(k, r);
            }
            r[rindex(cx, cz)] = v;
        }

        void load() {
            for (int t = 0; t < done.length; t++) {
                File f = file(t);
                if (!f.isFile()) continue;
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
                    //format 2: magic, region count, then (region key, 1024 bytes); the older chunk list format is dropped (it is redone, cheaply)
                    if (in.readInt() != 0x4D534332) throw new IOException("old format");
                    int n = in.readInt();
                    for (int i = 0; i < n; i++) {
                        long k = in.readLong();
                        byte[] r = new byte[1024];
                        in.readFully(r);
                        done[t].put(k, r);
                    }
                } catch (IOException e) {
                    done[t].clear();
                }
            }
        }

        void save() {
            try {
                Files.createDirectories(dir());
                for (int t = 0; t < done.length; t++) {
                    File tmp = new File(file(t).getPath() + ".tmp");
                    try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 1 << 16))) {
                        out.writeInt(0x4D534332);
                        out.writeInt(done[t].size());
                        for (var e : done[t].long2ObjectEntrySet()) {
                            out.writeLong(e.getLongKey());
                            out.write(e.getValue());
                        }
                    }
                    Files.move(tmp.toPath(), file(t).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                Logger.warn("noviux mapsync: could not save progress: " + e.getMessage());
            }
            lastSave = System.currentTimeMillis();
        }

        static long colKey(int lvl, int sx, int sz) {
            return ((long) lvl << 60) | ((long) (sx & 0x3FFFFFFF) << 30) | (sz & 0x3FFFFFFFL);
        }

        static int colLvl(long k) { return (int) (k >>> 60); }
        static int colX(long k) { return (int) (k << 4 >> 34); }
        static int colZ(long k) { return (int) (k << 34 >> 34); }

        /** waits while the heap is nearly full (SeedGen, the LOD store and the renderer need it more than the map does) */
        void memoryBackoff() throws InterruptedException {
            Runtime rt = Runtime.getRuntime();
            while (!stop) {
                long used = rt.totalMemory() - rt.freeMemory();
                if (used < rt.maxMemory() * 0.80) return;
                status = "paused, game memory is nearly full";
                Thread.sleep(1000);
            }
        }

        void run() {
            boolean ref = false;
            try {
                load();
                engine = voxy.getOrCreate(world, true);
                if (engine == null) {
                    status = "no LOD store open for this world";
                    return;
                }
                ref = true;
                listener = (section, flags, mask) -> {
                    if ((flags & WorldEngine.UPDATE_TYPE_BLOCK_BIT) != 0 && changed.size() < 100000) changed.add(colKey(section.lvl, section.x, section.z));
                };
                engine.addChangeListener(listener);
                status = "scanning the LOD store";
                //every section column that exists, per level (a column holds many y sections, the set dedupes them). Chunks are expanded one column at a time, never listed all at once.
                LongArrayList cols = new LongArrayList();
                for (int lvl = WorldEngine.MAX_LOD_LAYER; lvl >= 0 && !stop; lvl--) {
                    final int l = lvl;
                    var seen = new LongOpenHashSet();
                    engine.storage.iteratePositions(l, pos -> {
                        long k = ((long) WorldEngine.getX(pos) << 32) | (WorldEngine.getZ(pos) & 0xFFFFFFFFL);
                        if (seen.add(k)) cols.add(colKey(l, WorldEngine.getX(pos), WorldEngine.getZ(pos)));
                    });
                    Thread.sleep(0);
                }
                final int px = startCx, pz = startCz;
                long[] arr = cols.toLongArray();
                cols.clear();
                cols.trim();
                //nearest map region first (a LOD column never spans two regions), so one region at a time is open in the map mods and can be released
                LongArrays.quickSort(arr, (a, b) -> {
                    int c = Long.compare(regionDist(a, px, pz), regionDist(b, px, pz));
                    if (c != 0) return c;
                    c = Long.compare(regionKey(a), regionKey(b));
                    return c != 0 ? c : Integer.compare(colLvl(b), colLvl(a));//coarsest first: it already builds every chunk from the finest data there is
                });
                for (long c : arr) totalChunks += 1L << (2 + 2 * colLvl(c));
                Logger.info("noviux mapsync: " + arr.length + " LOD columns (" + totalChunks + " chunk slots) for " + targets.stream().map(MapTarget::id).toList());
                long lastLog = System.currentTimeMillis();
                long openRegion = Long.MIN_VALUE;
                for (int i = 0; i < arr.length && !stop; i++) {
                    long rk = regionKey(arr[i]);
                    if (rk != openRegion) {
                        if (openRegion != Long.MIN_VALUE) finishRegion(openRegion);
                        openRegion = rk;
                    }
                    processColumn(arr[i], false);
                    long now = System.currentTimeMillis();
                    if (now - lastSave > 60000) save();
                    status = "map sync " + (i + 1) + "/" + arr.length + " LOD columns (" + processed + " chunks given, " + skippedReal + " already mapped)";
                    if (now - lastLog > 30000) {
                        lastLog = now;
                        Logger.info("noviux mapsync: " + status);
                    }
                    drainChanged(64);
                }
                if (openRegion != Long.MIN_VALUE) finishRegion(openRegion);
                arr = null;
                status = "up to date (" + processed + " chunks given, " + skippedReal + " already mapped)";
                save();
                while (!stop) {
                    Thread.sleep(1000);
                    if (drainChanged(256) > 0) status = "up to date (" + processed + " chunks given, " + skippedReal + " already mapped)";
                    if (System.currentTimeMillis() - lastSave > 60000) save();
                }
            } catch (InterruptedException e) {
                //ended
            } catch (Throwable t) {
                Logger.error("noviux mapsync failed", t);
                status = "failed: " + t;
            } finally {
                if (engine != null && listener != null) engine.removeChangeListener(listener);
                if (ref && engine != null) engine.releaseRef();
                save();
            }
        }

        /** map region (32x32 chunks) of a column, packed: x in the high half */
        static long regionKey(long col) {
            int cx = colX(col) << (1 + colLvl(col)), cz = colZ(col) << (1 + colLvl(col));
            return ((long) (cx >> 5) << 32) | ((cz >> 5) & 0xFFFFFFFFL);
        }

        static long regionDist(long col, int px, int pz) {
            long k = regionKey(col);
            long dx = ((int) (k >> 32) << 5) + 16 - px, dz = ((int) k << 5) + 16 - pz;
            return dx * dx + dz * dz;
        }

        /** waits for the map mods to finish what was handed over for the region, then lets them write it out and free it */
        void finishRegion(long rk) throws InterruptedException {
            int rx = (int) (rk >> 32), rz = (int) rk;
            long until = System.currentTimeMillis() + 15000;
            for (MapTarget t : targets) {
                while (!stop && (clientQueued.get() > 0 || t.backlog() > 0) && System.currentTimeMillis() < until) Thread.sleep(50);
            }
            if (stop) return;
            Thread.sleep(300);//the last task of the region may still be running
            for (MapTarget t : targets) t.regionFinished(level, rx, rz);
        }

        static long dist(long col, int px, int pz) {
            int l = colLvl(col);
            long half = 1L << l;//half the column width in chunks (width = 2^(1+l))
            long dx = ((long) colX(col) << (1 + l)) + half - px, dz = ((long) colZ(col) << (1 + l)) + half - pz;
            return dx * dx + dz * dz;
        }

        /** handles up to max changed columns, returns how many */
        int drainChanged(int max) throws InterruptedException {
            int n = 0;
            var it = changed.iterator();
            var regions = new LongOpenHashSet();
            while (it.hasNext() && n < max && !stop) {
                long c = it.next();
                it.remove();
                processColumn(c, true);
                regions.add(regionKey(c));
                n++;
            }
            for (long rk : regions) finishRegion(rk);
            return n;
        }

        /** all chunks under one section column of the LOD store */
        void processColumn(long col, boolean fresh) throws InterruptedException {
            int lvl = colLvl(col), span = 1 << (1 + lvl);
            int x0 = colX(col) * span, z0 = colZ(col) * span;
            for (int dz = 0; dz < span && !stop; dz++) {
                for (int dx = 0; dx < span && !stop; dx++) processChunk(x0 + dx, z0 + dz, lvl, fresh);
            }
        }

        /** @param lvl level of the section that triggered this: a chunk is redone only when it was made from coarser data than that */
        void processChunk(int cx, int cz, int lvl, boolean fresh) throws InterruptedException {
            LodChunkBuilder.Result res = null;
            boolean any = false;
            for (int t = 0; t < targets.size(); t++) {
                byte have = get(t, cx, cz);
                if (have != UNDONE && have <= lvl) continue;
                if (have == 99 && !fresh) continue;//no usable LOD data here (tried again only when its LOD changes)
                MapTarget target = targets.get(t);
                while (!stop && !target.ready(level)) Thread.sleep(2000);
                if (stop) return;
                if (target.hasRealData(level, cx, cz)) {
                    put(t, cx, cz, (byte) 0);
                    skippedReal++;
                    continue;
                }
                if (res == null) {
                    memoryBackoff();
                    res = LodChunkBuilder.build(engine, level, cx, cz);
                    if (res == null) {
                        for (int u = 0; u < done.length; u++) put(u, cx, cz, (byte) 99);
                        return;
                    }
                }
                //backpressure
                while (!stop && (clientQueued.get() >= 24 || target.backlog() >= 64)) Thread.sleep(20);
                if (stop) return;
                if (target.clientThread()) {
                    clientQueued.incrementAndGet();
                    clientJobs.add(new Job(target, res.chunk));
                    put(t, cx, cz, (byte) res.finestLevel);
                } else if (target.submit(level, res.chunk)) {
                    put(t, cx, cz, (byte) res.finestLevel);
                } else {
                    Thread.sleep(50);
                    continue;
                }
                any = true;
            }
            if (any) processed++;
        }
    }
}
