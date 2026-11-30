package me.cortex.voxy.lodsync.client;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.client.VoxyClientInstance;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import me.cortex.voxy.lodsync.LodIndex;
import me.cortex.voxy.lodsync.LodNet;
import me.cortex.voxy.lodsync.SectionCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Client half of the multiplayer LODs. Asks the server which sections the regions around the player have, downloads the ones whose version it
 * does not have, writes them into the local LOD store (translating block state and biome ids), and uploads sections the server lacks that this
 * game made itself (SeedGen), within the server's limits. Remembers which server version each section is at, so a rejoin only downloads what
 * changed. Runs on its own low-priority thread.
 */
public final class LodSyncClient implements LodNet.ClientSink {
    public static final LodSyncClient INSTANCE = new LodSyncClient();

    /** the name of the sync thread: its writes are the server's data, not real chunks of this game */
    private static final String SYNC_THREAD = "Noviux LOD sync client";

    private ScheduledExecutorService worker;
    private volatile LodNet.Hello hello;
    private Session session;
    private long lastTick = System.nanoTime();
    private long lastSave = System.nanoTime();

    private LodSyncClient() {}

    /** one dimension of one server */
    private static final class Session {
        final String dimension;
        final WorldEngine engine;
        final Path receivedFile;
        final LodIndex local;
        final Long2IntOpenHashMap received = new Long2IntOpenHashMap(); // section id -> server version this game has
        final Long2LongOpenHashMap regionsAsked = new Long2LongOpenHashMap(); // region -> when asked
        final Long2LongOpenHashMap regionsDone = new Long2LongOpenHashMap(); // region -> when listed
        final LongLinkedOpenHashSet want = new LongLinkedOpenHashSet();
        final Long2LongOpenHashMap outstanding = new Long2LongOpenHashMap(); // id -> when asked
        final LongLinkedOpenHashSet uploadQueue = new LongLinkedOpenHashSet();
        final LongOpenHashSet uploaded = new LongOpenHashSet();
        final IntOpenHashSet statesUp = new IntOpenHashSet(), biomesUp = new IntOpenHashSet();
        int[] stateMap = new int[0], biomeMap = new int[0]; // server id -> this game's id, -1 unknown
        final WorldEngine.ISectionChangeCallback listener;
        /**
         * Where each local section came from, so the server can never replace real LODs with something worse. {@code real}: a real chunk of this
         * game changed the section (anything that is neither SeedGen nor this sync writing it). {@code legacy}: sections that were already in the
         * store before the origins were tracked; their origin is unknown, so they count as real for protection (never overwritten) but are not uploaded.
         */
        final Path originFile;
        final LongOpenHashSet real = new LongOpenHashSet();
        final LongOpenHashSet legacy = new LongOpenHashSet();
        boolean originDirty;
        double uploadTokens;
        int downloaded, uploadedCount, keptLocal;

        Session(String dimension, WorldEngine engine, Path receivedFile) {
            this.dimension = dimension;
            this.engine = engine;
            this.receivedFile = receivedFile;
            this.originFile = receivedFile.resolveSibling("noviux-lod-origin.bin");
            this.local = LodIndex.build(engine, null);
            this.loadReceived();
            // before the listener exists: what is in the store now is the baseline when no origins were saved yet
            this.loadOrigin();
            this.listener = (section, flags, neighbours) -> {
                this.local.bump(section.key);
                String thread = Thread.currentThread().getName();
                if (thread.startsWith("VoxySeedGen")) {
                    // SeedGen made this section here: whatever the server sent for it is no longer what this game has
                    synchronized (this.received) {
                        this.received.remove(section.key);
                    }
                } else if (!thread.equals(SYNC_THREAD)) {
                    // a real chunk (client ingest and its mip updates): this section has real LODs from now on
                    synchronized (this.real) {
                        if (this.real.add(section.key)) this.originDirty = true;
                    }
                }
            };
            engine.addChangeListener(this.listener);
        }

        /** local LODs the server's copy must never replace: real ones, and old ones whose origin is unknown */
        boolean keepsLocal(long id) {
            if (!this.local.has(id)) return false;
            synchronized (this.real) {
                return this.real.contains(id) || this.legacy.contains(id);
            }
        }

        boolean isReal(long id) {
            synchronized (this.real) {
                return this.real.contains(id);
            }
        }

        void loadOrigin() {
            if (Files.isRegularFile(this.originFile)) {
                try (var in = new DataInputStream(new InflaterInputStream(Files.newInputStream(this.originFile)))) {
                    if (in.readInt() == 1) {
                        int n = in.readInt();
                        for (int i = 0; i < n; i++) this.real.add(in.readLong());
                        n = in.readInt();
                        for (int i = 0; i < n; i++) this.legacy.add(in.readLong());
                        return;
                    }
                } catch (Exception e) {
                    Logger.warn("Noviux LOD sync: could not read " + this.originFile + ", everything in the store counts as kept", e);
                }
                // unreadable: be safe and protect everything that is there
                this.real.clear();
                this.legacy.clear();
            }
            for (long id : this.local.ids()) this.legacy.add(id);
            this.originDirty = true;
        }

        void saveOrigin() {
            long[] r, l;
            synchronized (this.real) {
                if (!this.originDirty) return;
                this.originDirty = false;
                r = this.real.toLongArray();
                l = this.legacy.toLongArray();
            }
            try {
                Files.createDirectories(this.originFile.getParent());
                Path tmp = this.originFile.resolveSibling(this.originFile.getFileName() + ".tmp");
                try (var out = new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(tmp)))) {
                    out.writeInt(1);
                    out.writeInt(r.length);
                    for (long id : r) out.writeLong(id);
                    out.writeInt(l.length);
                    for (long id : l) out.writeLong(id);
                }
                Files.move(tmp, this.originFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                synchronized (this.real) {
                    this.originDirty = true;
                }
                Logger.warn("Noviux LOD sync: could not save " + this.originFile, e);
            }
        }

        void loadReceived() {
            if (!Files.isRegularFile(this.receivedFile)) return;
            try (var in = new DataInputStream(new InflaterInputStream(Files.newInputStream(this.receivedFile)))) {
                if (in.readInt() != 1) return;
                int n = in.readInt();
                for (int i = 0; i < n; i++) this.received.put(in.readLong(), in.readInt());
            } catch (Exception e) {
                Logger.warn("Noviux LOD sync: could not read " + this.receivedFile, e);
                this.received.clear();
            }
        }

        void saveReceived() {
            long[] ids;
            int[] vs;
            synchronized (this.received) {
                ids = this.received.keySet().toLongArray();
                vs = new int[ids.length];
                for (int i = 0; i < ids.length; i++) vs[i] = this.received.get(ids[i]);
            }
            try {
                Files.createDirectories(this.receivedFile.getParent());
                try (var out = new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(this.receivedFile)))) {
                    out.writeInt(1);
                    out.writeInt(ids.length);
                    for (int i = 0; i < ids.length; i++) {
                        out.writeLong(ids[i]);
                        out.writeInt(vs[i]);
                    }
                }
            } catch (Exception e) {
                Logger.warn("Noviux LOD sync: could not save " + this.receivedFile, e);
            }
        }

        void close() {
            this.engine.removeChangeListener(this.listener);
            this.saveReceived();
            this.saveOrigin();
            try {
                this.engine.releaseRef();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---- lifecycle ----

    public static void init() {
        LodNet.clientSink = INSTANCE;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LodSyncClient.class);
    }

    private synchronized void ensureWorker() {
        if (this.worker != null) return;
        this.worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, SYNC_THREAD);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        this.worker.scheduleWithFixedDelay(this::tickSafely, 500, 100, TimeUnit.MILLISECONDS);
    }

    private void run(Runnable task) {
        ScheduledExecutorService w = this.worker;
        if (w == null) return;
        try {
            w.execute(() -> {
                try {
                    task.run();
                } catch (Throwable t) {
                    Logger.error("Noviux LOD sync task failed", t);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LodSyncClient c = INSTANCE;
        c.hello = null;
        ScheduledExecutorService w;
        synchronized (c) {
            w = c.worker;
            c.worker = null;
        }
        if (w != null) {
            w.execute(c::endSession);
            w.shutdown();
            try {
                w.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void endSession() {
        if (this.session != null) {
            Logger.info("Noviux LOD sync: " + this.session.dimension + " done, " + this.session.downloaded + " sections from the server, " + this.session.uploadedCount + " uploaded, " + this.session.keptLocal + " server sections not taken because the local ones are real");
            this.session.close();
            this.session = null;
        }
    }

    // ---- server messages (network thread: hand over to the sync thread) ----

    @Override
    public void hello(LodNet.Hello msg) {
        this.hello = msg;
        this.ensureWorker();
        Logger.info("Noviux LOD sync: the server shares LODs (up to " + msg.maxRadiusChunks() + " chunks, " + msg.sendBytesPerSecond() / 1024 + " KB/s down, "
                + (msg.uploadBytesPerSecond() > 0 ? msg.uploadBytesPerSecond() / 1024 + " KB/s up" : "no uploads") + ")");
    }

    @Override
    public void region(LodNet.Region msg) {
        this.run(() -> {
            Session s = this.session;
            if (s == null || !s.dimension.equals(msg.dimension())) return;
            s.regionsAsked.remove(msg.region());
            s.regionsDone.put(msg.region(), System.nanoTime());
            LongOpenHashSet serverHas = new LongOpenHashSet(msg.ids());
            synchronized (s.received) {
                for (int i = 0; i < msg.ids().length; i++) {
                    long id = msg.ids()[i];
                    if (s.received.get(id) != msg.versions()[i] && !s.outstanding.containsKey(id)) {
                        // real LODs of this game are never replaced by the server's copy (it can be SeedGen's, uploaded by anyone, or older)
                        if (s.keepsLocal(id)) s.keptLocal++;
                        else s.want.add(id);
                    }
                }
            }
            if (this.hello != null && this.hello.uploadBytesPerSecond() > 0) {
                for (long id : s.local.region(msg.region()).ids()) {
                    boolean madeHere;
                    synchronized (s.received) {
                        madeHere = !s.received.containsKey(id);
                    }
                    // only sections a real chunk of this game wrote go up: SeedGen's terrain is made from the seed by everyone anyway, and
                    // uploaded it would take the place of real LODs on the server (an upload never replaces what the server has)
                    if (madeHere && s.isReal(id) && !serverHas.contains(id) && !s.uploaded.contains(id)) s.uploadQueue.add(id);
                }
            }
        });
    }

    @Override
    public void section(LodNet.Section msg) {
        this.run(() -> {
            Session s = this.session;
            if (s == null || !s.dimension.equals(msg.dimension())) return;
            s.outstanding.remove(msg.id());
            // the section became real here while it was on its way
            if (s.keepsLocal(msg.id())) {
                s.keptLocal++;
                return;
            }
            var mapper = s.engine.getMapper();
            for (int i = 0; i < msg.stateIds().length; i++) {
                BlockState state = parseState(msg.states()[i]);
                int sid = msg.stateIds()[i];
                s.stateMap = LodNet.grow(s.stateMap, sid);
                s.stateMap[sid] = state == null ? 0 : mapper.getIdForBlockState(state); // unknown here (missing mod): air
            }
            for (int i = 0; i < msg.biomeIds().length; i++) {
                int bid = msg.biomeIds()[i];
                s.biomeMap = LodNet.grow(s.biomeMap, bid);
                s.biomeMap[bid] = mapper.getIdForBiomeName(msg.biomes()[i]);
            }
            if (SectionCodec.write(s.engine, msg.id(), msg.data(), msg.rawSize(), s.stateMap, s.biomeMap)) {
                synchronized (s.received) {
                    s.received.put(msg.id(), msg.version());
                }
                s.downloaded++;
            }
        });
    }

    private static BlockState parseState(CompoundTag tag) {
        if (tag == null || !tag.contains("block_state")) return null;
        return BlockState.CODEC.parse(NbtOps.INSTANCE, tag.get("block_state")).result().orElse(null);
    }

    // ---- the sync thread ----

    private void tickSafely() {
        try {
            this.tick();
        } catch (Throwable t) {
            Logger.error("Noviux LOD sync failed", t);
        }
    }

    private void tick() {
        LodNet.Hello h = this.hello;
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        if (h == null || level == null || player == null || mc.getConnection() == null) return;
        String dim = level.dimension().location().toString();
        if (this.session == null || !this.session.dimension.equals(dim)) {
            this.endSession();
            this.session = this.startSession(level, dim);
            if (this.session == null) return;
        }
        Session s = this.session;
        long now = System.nanoTime();
        double dt = Math.min(1.0, (now - this.lastTick) / 1e9);
        this.lastTick = now;
        double px = player.getX(), pz = player.getZ();

        int radiusChunks = Math.min(h.maxRadiusChunks(), Math.round(VoxyConfig.CONFIG.sectionRenderDistance * 32));
        int regionRadius = Math.max(1, (radiusChunks + 31) / 32);
        int prx = Math.floorDiv((int) Math.floor(px), 512), prz = Math.floorDiv((int) Math.floor(pz), 512);

        // 1. region lists, nearest first, a few at a time; listed regions are asked again after ten minutes (the server pushes changes meanwhile)
        s.regionsAsked.long2LongEntrySet().removeIf(e -> now - e.getLongValue() > 30_000_000_000L);
        s.regionsDone.long2LongEntrySet().removeIf(e -> now - e.getLongValue() > 600_000_000_000L);
        if (s.regionsAsked.size() < 8) {
            List<Long> ask = new ArrayList<>();
            outer:
            for (int r = 0; r <= regionRadius; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r || dx * dx + dz * dz > regionRadius * regionRadius + 1) continue;
                        long key = SectionCodec.regionKey(prx + dx, prz + dz);
                        if (s.regionsDone.containsKey(key) || s.regionsAsked.containsKey(key)) continue;
                        ask.add(key);
                        s.regionsAsked.put(key, now);
                        if (ask.size() + s.regionsAsked.size() >= 16) break outer;
                    }
                }
            }
            if (!ask.isEmpty()) LodNet.CHANNEL.sendToServer(new LodNet.RegionsWanted(dim, ask.stream().mapToLong(Long::longValue).toArray()));
        }

        // 2. sections: skip what lies inside the real view (those chunks arrive themselves). Real chunks come first: LODs share the connection
        // with them (a relayed Essential connection is slow), so nothing new is asked for while real chunks around the player are still missing,
        // and only a few sections are asked for at a time, so the ones already on their way never hold up a real chunk for long.
        s.outstanding.long2LongEntrySet().removeIf(e -> now - e.getLongValue() > 60_000_000_000L);
        double near = (mc.options.getEffectiveRenderDistance() + 1) * 16.0;
        double far = radiusChunks * 16.0;
        boolean waitingForChunks = missingRealChunks(level, player, Math.min(8, mc.options.getEffectiveRenderDistance()));
        if (!waitingForChunks && s.outstanding.size() < MAX_OUTSTANDING / 2 && !s.want.isEmpty()) {
            int max = MAX_OUTSTANDING - s.outstanding.size();
            long[] batch = new long[max];
            double[] scores = new double[max];
            int n = 0;
            // pick the best sections for where the player is NOW (nearest first, ahead of the view before behind it). Sections outside [near, far]
            // right now stay queued: the player moves, so they can be in range a moment later (they used to be dropped here and only came back
            // with the next region listing, ten minutes later, which left far detail stale after moving)
            double yaw = Math.toRadians(player.getYRot());
            double lx = -Math.sin(yaw), lz = Math.cos(yaw);
            var it = s.want.iterator();
            while (it.hasNext()) {
                long id = it.nextLong();
                if (s.outstanding.containsKey(id)) { it.remove(); continue; }
                double d = SectionCodec.blockDistance(id, px, pz);
                if (d < near || d > far) continue;
                int size = 32 << WorldEngine.getLevel(id);
                double cx = (WorldEngine.getX(id) + 0.5) * size - px, cz = (WorldEngine.getZ(id) + 0.5) * size - pz;
                double len = Math.sqrt(cx * cx + cz * cz);
                double dot = len < 1e-6 ? 1.0 : (cx * lx + cz * lz) / len;
                double score = d * (1.25 - 0.25 * dot);
                if (n == max && score >= scores[n - 1]) continue;
                int i = n < max ? n++ : n - 1;
                while (i > 0 && scores[i - 1] > score) { scores[i] = scores[i - 1]; batch[i] = batch[i - 1]; i--; }
                scores[i] = score;
                batch[i] = id;
            }
            for (int i = 0; i < n; i++) {
                s.want.remove(batch[i]);
                s.outstanding.put(batch[i], now);
            }
            if (n > 0) LodNet.CHANNEL.sendToServer(new LodNet.SectionsWanted(dim, Arrays.copyOf(batch, n)));
        }

        // 3. uploads: what this game made itself and the server lacks, paced to what the server accepts (also held while real chunks are missing)
        int upRate = h.uploadBytesPerSecond();
        if (upRate > 0 && !waitingForChunks) {
            s.uploadTokens = Math.min(upRate, s.uploadTokens + upRate * dt);
            while (s.uploadTokens > 0 && !s.uploadQueue.isEmpty()) {
                long id = s.uploadQueue.removeFirstLong();
                s.uploaded.add(id);
                if (SectionCodec.blockDistance(id, px, pz) > far) continue;
                SectionCodec.Encoded enc = SectionCodec.read(s.engine, id);
                if (enc == null) continue;
                this.sendMappings(s, enc);
                int parts = (enc.data().length + LodNet.UPLOAD_PIECE - 1) / LodNet.UPLOAD_PIECE;
                if (parts > 32) continue;
                for (int p = 0; p < parts; p++) {
                    int from = p * LodNet.UPLOAD_PIECE;
                    byte[] piece = Arrays.copyOfRange(enc.data(), from, Math.min(enc.data().length, from + LodNet.UPLOAD_PIECE));
                    LodNet.CHANNEL.sendToServer(new LodNet.UploadPiece(dim, id, enc.rawSize(), p, parts, piece));
                }
                s.uploadTokens -= enc.data().length;
                s.uploadedCount++;
            }
        }

        if (now - this.lastSave > 120_000_000_000L) {
            this.lastSave = now;
            s.saveReceived();
            s.saveOrigin();
        }
    }

    /** tells the server this game's ids for the block states and biomes of a section it uploads (in packets under the 32 KB client limit) */
    private void sendMappings(Session s, SectionCodec.Encoded enc) {
        var mapper = s.engine.getMapper();
        List<Integer> sids = new ArrayList<>();
        List<CompoundTag> states = new ArrayList<>();
        List<Integer> bids = new ArrayList<>();
        List<String> biomes = new ArrayList<>();
        int bytes = 0;
        for (int id : enc.blockIds()) {
            if (s.statesUp.contains(id)) continue;
            var encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, mapper.getBlockStateFromBlockId(id)).result();
            if (encoded.isEmpty()) continue;
            CompoundTag tag = new CompoundTag();
            tag.put("block_state", encoded.get());
            sids.add(id);
            states.add(tag);
            s.statesUp.add(id);
            bytes += 64 + tag.toString().length();
            if (bytes > 20_000) {
                this.flushMappings(sids, states, bids, biomes);
                bytes = 0;
            }
        }
        for (int id : enc.biomeIds()) {
            if (s.biomesUp.contains(id)) continue;
            String name = mapper.getBiomeName(id);
            if (name == null) continue;
            bids.add(id);
            biomes.add(name);
            s.biomesUp.add(id);
        }
        this.flushMappings(sids, states, bids, biomes);
    }

    private void flushMappings(List<Integer> sids, List<CompoundTag> states, List<Integer> bids, List<String> biomes) {
        if (sids.isEmpty() && bids.isEmpty()) return;
        LodNet.CHANNEL.sendToServer(new LodNet.Mappings(sids.stream().mapToInt(Integer::intValue).toArray(), states.toArray(new CompoundTag[0]),
                bids.stream().mapToInt(Integer::intValue).toArray(), biomes.toArray(new String[0])));
        sids.clear();
        states.clear();
        bids.clear();
        biomes.clear();
    }

    /** sections asked for and not yet received, at most */
    private static final int MAX_OUTSTANDING = 48;

    /** true while a chunk within {@code radius} chunks of the player has not arrived from the server yet */
    private static boolean missingRealChunks(net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.world.entity.player.Player player, int radius) {
        int pcx = player.blockPosition().getX() >> 4, pcz = player.blockPosition().getZ() >> 4;
        var source = level.getChunkSource();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                if (!source.hasChunk(pcx + dx, pcz + dz)) return true;
            }
        }
        return false;
    }

    private Session startSession(net.minecraft.client.multiplayer.ClientLevel level, String dim) {
        var instance = VoxyCommon.getInstance();
        if (!(instance instanceof VoxyClientInstance client)) return null;
        WorldIdentifier id = WorldIdentifier.of(level);
        WorldEngine engine = instance.getOrCreate(id, true);
        if (engine == null) return null;
        Path file = client.getStorageBasePath().resolve(id.getWorldId()).resolve("noviux-server-versions.bin");
        Logger.info("Noviux LOD sync: started for " + dim);
        return new Session(dim, engine, file);
    }

    /** one line for the debug screen */
    public String status() {
        Session s = this.session;
        if (this.hello == null) return null;
        if (s == null) return "LOD sync: waiting";
        return "LOD sync: " + s.downloaded + " down, " + s.uploadedCount + " up, " + s.want.size() + " queued, " + s.outstanding.size() + " asked";
    }
}
