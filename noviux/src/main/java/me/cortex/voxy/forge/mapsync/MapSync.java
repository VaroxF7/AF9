package me.cortex.voxy.forge.mapsync;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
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
        final ConcurrentLinkedQueue<long[]> changed = new ConcurrentLinkedQueue<>();
        final Long2ByteOpenHashMap[] done;
        final Long2ByteOpenHashMap cand = new Long2ByteOpenHashMap();
        WorldEngine engine;
        WorldEngine.ISectionChangeCallback listener;
        int processed, skippedReal, total;
        long lastSave = System.currentTimeMillis();

        Session(VoxyInstance voxy, WorldIdentifier world, ClientLevel level, List<MapTarget> targets, int cx, int cz) {
            this.voxy = voxy;
            this.world = world;
            this.level = level;
            this.targets = targets;
            this.startCx = cx;
            this.startCz = cz;
            this.done = new Long2ByteOpenHashMap[targets.size()];
            for (int i = 0; i < done.length; i++) {
                done[i] = new Long2ByteOpenHashMap();
                done[i].defaultReturnValue(UNDONE);
            }
            this.cand.defaultReturnValue(UNDONE);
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

        void load() {
            for (int t = 0; t < done.length; t++) {
                File f = file(t);
                if (!f.isFile()) continue;
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
                    int n = in.readInt();
                    for (int i = 0; i < n; i++) done[t].put(in.readLong(), in.readByte());
                } catch (IOException e) {
                    Logger.warn("noviux mapsync: progress file " + f.getName() + " unreadable, starting over: " + e.getMessage());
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
                        out.writeInt(done[t].size());
                        for (var e : done[t].long2ByteEntrySet()) {
                            out.writeLong(e.getLongKey());
                            out.writeByte(e.getByteValue());
                        }
                    }
                    Files.move(tmp.toPath(), file(t).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                Logger.warn("noviux mapsync: could not save progress: " + e.getMessage());
            }
            lastSave = System.currentTimeMillis();
        }

        static long key(int cx, int cz) {
            return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        }

        /** chunks covered by one section column of a level: the finest level wins */
        void addRange(int lvl, int sx, int sz) {
            int span = 1 << (1 + lvl);
            int x0 = sx * span, z0 = sz * span;
            for (int dz = 0; dz < span; dz++) {
                for (int dx = 0; dx < span; dx++) {
                    long k = key(x0 + dx, z0 + dz);
                    if (cand.get(k) > lvl) cand.put(k, (byte) lvl);
                }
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
                    if ((flags & WorldEngine.UPDATE_TYPE_BLOCK_BIT) != 0) changed.add(new long[]{section.lvl, section.x, section.z});
                };
                engine.addChangeListener(listener);
                status = "scanning the LOD store";
                //every section column that exists, per level (a section column holds many y sections, the set dedupes them)
                for (int lvl = 0; lvl <= WorldEngine.MAX_LOD_LAYER && !stop; lvl++) {
                    final int l = lvl;
                    var seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
                    engine.storage.iteratePositions(l, pos -> {
                        long k = key(WorldEngine.getX(pos), WorldEngine.getZ(pos));
                        if (seen.add(k)) addRange(l, (int) (k >> 32), (int) k);
                    });
                }
                total = cand.size();
                LongArrayList order = new LongArrayList(cand.keySet());
                final int px = startCx, pz = startCz;
                long[] arr = order.toLongArray();
                //nearest first
                Long[] boxed = new Long[arr.length];
                for (int i = 0; i < arr.length; i++) boxed[i] = arr[i];
                java.util.Arrays.sort(boxed, java.util.Comparator.comparingLong(k -> {
                    long dx = (int) (k >> 32) - px, dz = (int) (long) k - pz;
                    return dx * dx + dz * dz;
                }));
                Logger.info("noviux mapsync: " + total + " chunks of LOD data to give to " + targets.stream().map(MapTarget::id).toList());
                long lastLog = System.currentTimeMillis();
                for (int i = 0; i < boxed.length && !stop; i++) {
                    drainChanged();
                    processChunk(boxed[i]);
                    long now = System.currentTimeMillis();
                    if (now - lastSave > 60000) save();
                    if (now - lastLog > 30000) {
                        lastLog = now;
                        Logger.info("noviux mapsync: " + status);
                    }
                    status = "map sync " + (i + 1) + "/" + boxed.length + " chunks (" + processed + " given, " + skippedReal + " already mapped)";
                }
                //idle: only live changes from now on
                status = "up to date (" + processed + " chunks given, " + skippedReal + " already mapped)";
                save();
                while (!stop) {
                    Thread.sleep(1000);
                    drainChanged();
                    processPendingChanged();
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

        final LongArrayList pending = new LongArrayList();

        void drainChanged() {
            long[] c;
            while ((c = changed.poll()) != null) {
                int lvl = (int) c[0];
                int span = 1 << (1 + lvl);
                for (int dz = 0; dz < span; dz++) {
                    for (int dx = 0; dx < span; dx++) {
                        long k = key((int) c[1] * span + dx, (int) c[2] * span + dz);
                        if (cand.get(k) > lvl) cand.put(k, (byte) lvl);
                        if (needs(k)) pending.add(k);
                    }
                }
            }
        }

        void processPendingChanged() throws InterruptedException {
            //chunks of fresh LOD data that the player is not standing in: wait until the section settled (one second)
            int n = Math.min(pending.size(), 64);
            for (int i = 0; i < n; i++) processChunk(pending.removeLong(pending.size() - 1));
        }

        boolean needs(long k) {
            byte lvl = cand.get(k);
            for (int t = 0; t < done.length; t++) if (done[t].get(k) > lvl) return true;
            return false;
        }

        void processChunk(long k) throws InterruptedException {
            if (!needs(k)) return;
            int cx = (int) (k >> 32), cz = (int) k;
            //wait for a map mod that is ready (JourneyMap only maps while a world is open and mapping is on)
            LodChunkBuilder.Result res = null;
            for (int t = 0; t < targets.size(); t++) {
                MapTarget target = targets.get(t);
                byte lvl = cand.get(k);
                if (done[t].get(k) <= lvl) continue;
                while (!stop && !target.ready(level)) Thread.sleep(2000);
                if (stop) return;
                if (target.hasRealData(level, cx, cz)) {
                    done[t].put(k, (byte) 0);
                    skippedReal++;
                    continue;
                }
                if (res == null) {
                    res = LodChunkBuilder.build(engine, level, cx, cz);
                    if (res == null) {
                        for (int u = 0; u < done.length; u++) done[u].put(k, (byte) 99);//nothing usable, not tried again this world
                        return;
                    }
                }
                //backpressure
                while (!stop && (clientQueued.get() >= 48 || target.backlog() >= 96)) Thread.sleep(20);
                if (stop) return;
                if (target.clientThread()) {
                    clientQueued.incrementAndGet();
                    clientJobs.add(new Job(target, res.chunk));
                    done[t].put(k, (byte) res.finestLevel);
                } else if (target.submit(level, res.chunk)) {
                    done[t].put(k, (byte) res.finestLevel);
                } else {
                    Thread.sleep(50);
                }
                processed++;
            }
        }
    }
}
