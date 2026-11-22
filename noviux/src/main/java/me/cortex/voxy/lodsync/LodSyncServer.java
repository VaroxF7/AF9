package me.cortex.voxy.lodsync;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import me.cortex.voxy.server.LodServerConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Server half of the multiplayer LODs (dedicated server or the hosting player's game). Lists regions, sends the sections a player asks for,
 * pushes sections that change in regions the player is watching, and takes uploads that fill gaps. All of it runs on one low-priority sync
 * thread, never on the server thread, and every player has a byte budget per second each way, plus one for all uploads together.
 */
public final class LodSyncServer {
    private LodSyncServer() {}

    private static volatile MinecraftServer server;
    private static ScheduledExecutorService worker;
    private static final Map<ResourceKey<Level>, Dim> DIMS = new ConcurrentHashMap<>();
    private static final Map<UUID, Peer> PEERS = new ConcurrentHashMap<>();
    private static final Object GLOBAL_LOCK = new Object();
    private static double globalUploadTokens;
    private static long lastTick = System.nanoTime();

    /** one dimension's store, its index and the listener that versions its changes */
    private static final class Dim {
        final ResourceKey<Level> key;
        final WorldEngine engine;
        final Path indexFile;
        volatile LodIndex index; // null while being built
        WorldEngine.ISectionChangeCallback listener;

        Dim(ResourceKey<Level> key, WorldEngine engine, Path indexFile) {
            this.key = key;
            this.engine = engine;
            this.indexFile = indexFile;
        }
    }

    /** one player with Noviux */
    private static final class Peer {
        final ServerPlayer player;
        volatile String dimension = "";
        final LongLinkedOpenHashSet want = new LongLinkedOpenHashSet();
        final LongLinkedOpenHashSet regionsWanted = new LongLinkedOpenHashSet();
        final LongOpenHashSet watched = new LongOpenHashSet();
        final IntOpenHashSet statesSent = new IntOpenHashSet();
        final IntOpenHashSet biomesSent = new IntOpenHashSet();
        final Int2IntOpenHashMap stateIn = new Int2IntOpenHashMap(); // client's state id -> server's
        final Int2IntOpenHashMap biomeIn = new Int2IntOpenHashMap();
        final Map<Long, Upload> uploads = new ConcurrentHashMap<>();
        double sendTokens, uploadTokens;

        Peer(ServerPlayer player) {
            this.player = player;
            this.stateIn.defaultReturnValue(-1);
            this.biomeIn.defaultReturnValue(-1);
        }
    }

    private static final class Upload {
        final int rawSize, parts;
        final byte[][] pieces;
        int received;
        final long started = System.nanoTime();

        Upload(int rawSize, int parts) {
            this.rawSize = rawSize;
            this.parts = parts;
            this.pieces = new byte[parts][];
        }
    }

    private static boolean enabled() {
        return server != null && LodServerConfig.get().enabled && VoxyCommon.getInstance() != null;
    }

    // ---- lifecycle ----

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!LodServerConfig.get().enabled) return;
        server = event.getServer();
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Noviux LOD sync");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        worker.scheduleWithFixedDelay(LodSyncServer::tickSafely, 100, 50, TimeUnit.MILLISECONDS);
        worker.scheduleWithFixedDelay(LodSyncServer::saveIndexes, 5, 5, TimeUnit.MINUTES);
        // index the stores now, so the first player does not wait (a hosted world's store opens with the host's game: indexed on first use then)
        if (VoxyCommon.getInstance() != null) {
            for (ServerLevel level : server.getAllLevels()) Worker.run(() -> dimFor(level));
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ScheduledExecutorService w = worker;
        worker = null;
        if (w != null) {
            w.shutdownNow();
            try {
                w.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        for (Dim dim : DIMS.values()) {
            if (dim.listener != null) dim.engine.removeChangeListener(dim.listener);
            LodIndex index = dim.index;
            if (index != null) index.save(dim.indexFile);
            try {
                dim.engine.releaseRef();
            } catch (Throwable ignored) {
            }
        }
        DIMS.clear();
        PEERS.clear();
        server = null;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !enabled()) return;
        if (!LodNet.CHANNEL.isRemotePresent(player.connection.connection)) return;
        if (!shares(player)) return;
        PEERS.put(player.getUUID(), new Peer(player));
        LodServerConfig c = LodServerConfig.get();
        LodNet.send(player, new LodNet.Hello(c.maxRadiusChunks, c.sendKBpsPerPlayer * 1024, c.uploadKBpsPerPlayer * 1024));
    }

    /** a hosted world shares only with others: the host's own game has its LODs already */
    private static boolean shares(ServerPlayer player) {
        return !player.server.isSingleplayerOwner(player.getGameProfile());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PEERS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Peer peer = PEERS.get(event.getEntity().getUUID());
        if (peer == null) return;
        synchronized (peer) {
            peer.want.clear();
            peer.regionsWanted.clear();
            peer.watched.clear();
            peer.uploads.clear();
        }
    }

    // ---- requests (network threads: queue only) ----

    static void regionsWanted(ServerPlayer player, LodNet.RegionsWanted msg) {
        Peer peer = PEERS.get(player.getUUID());
        if (peer == null) return;
        synchronized (peer) {
            peer.dimension = msg.dimension();
            for (long r : msg.regions()) if (peer.regionsWanted.size() < 4096) peer.regionsWanted.add(r);
        }
    }

    static void sectionsWanted(ServerPlayer player, LodNet.SectionsWanted msg) {
        Peer peer = PEERS.get(player.getUUID());
        if (peer == null) return;
        synchronized (peer) {
            peer.dimension = msg.dimension();
            for (long id : msg.ids()) if (peer.want.size() < 65536) peer.want.add(id);
        }
    }

    static void mappings(ServerPlayer player, LodNet.Mappings msg) {
        Peer peer = PEERS.get(player.getUUID());
        if (peer == null || LodServerConfig.get().uploadKBpsPerPlayer <= 0) return;
        Worker.run(() -> {
            Dim dim = dimFor(player.serverLevel());
            if (dim == null) return;
            var mapper = dim.engine.getMapper();
            for (int i = 0; i < msg.stateIds().length; i++) {
                BlockState state = parseState(msg.states()[i]);
                if (state != null) synchronized (peer) { peer.stateIn.put(msg.stateIds()[i], mapper.getIdForBlockState(state)); }
            }
            for (int i = 0; i < msg.biomeIds().length; i++) {
                String name = msg.biomes()[i];
                if (ResourceLocation.tryParse(name) == null) continue;
                // only biomes the server knows: an uploaded section may not invent new ones
                if (player.server.registryAccess().registryOrThrow(Registries.BIOME).containsKey(new ResourceLocation(name))) {
                    synchronized (peer) { peer.biomeIn.put(msg.biomeIds()[i], mapper.getIdForBiomeName(name)); }
                }
            }
        });
    }

    static void uploadPiece(ServerPlayer player, LodNet.UploadPiece msg) {
        Peer peer = PEERS.get(player.getUUID());
        LodServerConfig c = LodServerConfig.get();
        if (peer == null || c.uploadKBpsPerPlayer <= 0 || c.uploadKBpsTotal <= 0) return;
        if (msg.parts() <= 0 || msg.parts() > 32 || msg.part() < 0 || msg.part() >= msg.parts()) return;
        if (msg.rawSize() <= 0 || msg.rawSize() > SectionCodec.MAX_RAW) return;
        // budgets: the player's and everyone's together; over budget the piece is dropped (the client paces itself to the advertised rate)
        synchronized (peer) {
            if (peer.uploadTokens < msg.bytes().length) return;
            peer.uploadTokens -= msg.bytes().length;
        }
        synchronized (GLOBAL_LOCK) {
            if (globalUploadTokens < msg.bytes().length) return;
            globalUploadTokens -= msg.bytes().length;
        }
        if (peer.uploads.size() > 64) return;
        Upload up = peer.uploads.computeIfAbsent(msg.id(), k -> new Upload(msg.rawSize(), msg.parts()));
        boolean complete;
        synchronized (up) {
            if (up.parts != msg.parts() || up.rawSize != msg.rawSize() || up.pieces[msg.part()] != null) return;
            up.pieces[msg.part()] = msg.bytes();
            complete = ++up.received == up.parts;
        }
        if (!complete) return;
        peer.uploads.remove(msg.id());
        Worker.run(() -> acceptUpload(peer, msg.dimension(), msg.id(), up));
    }

    private static void acceptUpload(Peer peer, String dimension, long id, Upload up) {
        ServerLevel level = peer.player.serverLevel();
        if (!level.dimension().location().toString().equals(dimension)) return;
        Dim dim = dimFor(level);
        if (dim == null || dim.index == null) return;
        // gap filling only: the server's own LODs (from real chunks) are never replaced by an upload
        if (dim.index.has(id)) return; // the index lists every section the store has, saved or not yet
        if (SectionCodec.blockDistance(id, peer.player.getX(), peer.player.getZ()) > LodServerConfig.get().maxRadiusChunks * 16.0) return;
        var data = new ByteArrayOutputStream();
        for (byte[] piece : up.pieces) data.writeBytes(piece);
        int[] states, biomes;
        synchronized (peer) {
            states = toArray(peer.stateIn);
            biomes = toArray(peer.biomeIn);
        }
        if (!SectionCodec.write(dim.engine, id, data.toByteArray(), up.rawSize, states, biomes)) {
            Logger.warn("Noviux LOD sync: rejected an upload from " + peer.player.getScoreboardName() + " (not a valid section, or unknown ids)");
        }
    }

    private static int[] toArray(Int2IntOpenHashMap map) {
        int max = -1;
        for (int k : map.keySet()) max = Math.max(max, k);
        int[] out = new int[max + 1];
        java.util.Arrays.fill(out, -1);
        map.int2IntEntrySet().forEach(e -> out[e.getIntKey()] = e.getIntValue());
        return out;
    }

    private static BlockState parseState(CompoundTag tag) {
        if (tag == null) return null;
        var parsed = BlockState.CODEC.parse(NbtOps.INSTANCE, tag.get("block_state"));
        return parsed.result().orElse(null);
    }

    // ---- the sync thread ----

    /** runs work on the sync thread (or drops it when the sync is not running) */
    private static final class Worker {
        static void run(Runnable task) {
            ScheduledExecutorService w = worker;
            if (w != null) {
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
        }
    }

    private static void tickSafely() {
        try {
            tick();
        } catch (Throwable t) {
            Logger.error("Noviux LOD sync failed", t);
        }
    }

    private static void tick() {
        if (!enabled()) return;
        LodServerConfig c = LodServerConfig.get();
        long now = System.nanoTime();
        double dt = Math.min(1.0, (now - lastTick) / 1e9);
        lastTick = now;
        synchronized (GLOBAL_LOCK) {
            globalUploadTokens = Math.min(c.uploadKBpsTotal * 1024.0, globalUploadTokens + c.uploadKBpsTotal * 1024.0 * dt);
        }
        for (Peer peer : PEERS.values()) {
            if (peer.player.hasDisconnected()) {
                PEERS.remove(peer.player.getUUID());
                continue;
            }
            synchronized (peer) {
                peer.sendTokens = Math.min(c.sendKBpsPerPlayer * 1024.0, peer.sendTokens + c.sendKBpsPerPlayer * 1024.0 * dt);
                peer.uploadTokens = Math.min(c.uploadKBpsPerPlayer * 1024.0, peer.uploadTokens + c.uploadKBpsPerPlayer * 1024.0 * dt);
                peer.uploads.values().removeIf(u -> now - u.started > 60_000_000_000L);
            }
            serve(peer, c);
        }
    }

    private static void serve(Peer peer, LodServerConfig c) {
        ServerLevel level = peer.player.serverLevel();
        String dimName = level.dimension().location().toString();
        if (!dimName.equals(peer.dimension)) return; // the client has not caught up with a dimension change yet
        Dim dim = dimFor(level);
        if (dim == null || dim.index == null) return;
        double maxDist = c.maxRadiusChunks * 16.0;
        // region lists first: small, and they decide what the client asks for
        for (int i = 0; i < 8; i++) {
            long region;
            synchronized (peer) {
                if (peer.regionsWanted.isEmpty()) break;
                region = peer.regionsWanted.removeFirstLong();
                peer.watched.add(region);
            }
            LodIndex.Region list = dim.index.region(region);
            LodNet.send(peer.player, new LodNet.Region(dimName, region, list.ids(), list.versions()));
            synchronized (peer) { peer.sendTokens -= 16 + list.ids().length * 10; }
        }
        while (true) {
            // real chunks first: only while the connection has nothing piled up, so a LOD never queues in front of the chunks around a player
            if (!connectionIdle(peer.player)) return;
            long id;
            synchronized (peer) {
                if (peer.sendTokens <= 0 || peer.want.isEmpty()) return;
                id = peer.want.removeFirstLong();
            }
            if (SectionCodec.blockDistance(id, peer.player.getX(), peer.player.getZ()) > maxDist) continue;
            SectionCodec.Encoded enc = SectionCodec.read(dim.engine, id);
            if (enc == null) continue;
            int version = dim.index.version(id);
            if (version == 0) version = dim.index.bump(id);
            var mapper = dim.engine.getMapper();
            List<Integer> stateIds = new ArrayList<>();
            List<CompoundTag> states = new ArrayList<>();
            List<Integer> biomeIds = new ArrayList<>();
            List<String> biomes = new ArrayList<>();
            synchronized (peer) {
                for (int s : enc.blockIds()) {
                    if (peer.statesSent.contains(s)) continue;
                    BlockState state = mapper.getBlockStateFromBlockId(s);
                    var encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state).result();
                    if (encoded.isEmpty()) continue;
                    CompoundTag tag = new CompoundTag();
                    tag.put("block_state", encoded.get());
                    stateIds.add(s);
                    states.add(tag);
                    peer.statesSent.add(s);
                }
                for (int b : enc.biomeIds()) {
                    if (peer.biomesSent.contains(b)) continue;
                    String name = mapper.getBiomeName(b);
                    if (name == null) continue;
                    biomeIds.add(b);
                    biomes.add(name);
                    peer.biomesSent.add(b);
                }
                peer.sendTokens -= enc.data().length + 32;
            }
            LodNet.send(peer.player, new LodNet.Section(dimName, id, version, enc.rawSize(), enc.data(),
                    stateIds.stream().mapToInt(Integer::intValue).toArray(), states.toArray(new CompoundTag[0]),
                    biomeIds.stream().mapToInt(Integer::intValue).toArray(), biomes.toArray(new String[0])));
        }
    }

    private static boolean connectionIdle(ServerPlayer player) {
        try {
            var channel = player.connection.connection.channel();
            return channel == null || channel.isWritable();
        } catch (Throwable t) {
            return true;
        }
    }

    /** the store and index of a dimension, set up on first use (the index is built on the sync thread) */
    private static Dim dimFor(ServerLevel level) {
        Dim dim = DIMS.get(level.dimension());
        if (dim != null) return dim;
        var instance = VoxyCommon.getInstance();
        if (instance == null) return null;
        WorldIdentifier id = WorldIdentifier.of(level);
        WorldEngine engine = instance.getOrCreate(id, true); // the reference keeps the store open while the server runs
        if (engine == null) return null;
        Path file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("voxy").resolve(id.getWorldId()).resolve("noviux-lod-index.bin");
        Dim fresh = new Dim(level.dimension(), engine, file);
        Dim prev = DIMS.putIfAbsent(level.dimension(), fresh);
        if (prev != null) {
            engine.releaseRef();
            return prev;
        }
        Worker.run(() -> {
            LodIndex index = LodIndex.build(engine, file);
            fresh.listener = (section, flags, neighbours) -> changed(fresh, section);
            engine.addChangeListener(fresh.listener);
            fresh.index = index;
        });
        return fresh;
    }

    /** a section of the store changed: new version, and players watching its region get it (unless it is inside their real view) */
    private static void changed(Dim dim, WorldSection section) {
        LodIndex index = dim.index;
        if (index == null) return;
        long id = section.key;
        index.bump(id);
        long region = SectionCodec.regionOf(id);
        String dimName = dim.key.location().toString();
        for (Peer peer : PEERS.values()) {
            if (!dimName.equals(peer.dimension)) continue;
            double near = (peer.player.server.getPlayerList().getViewDistance() + 1) * 16.0;
            if (SectionCodec.blockDistance(id, peer.player.getX(), peer.player.getZ()) < near) continue;
            synchronized (peer) {
                if (peer.watched.contains(region) && peer.want.size() < 65536) peer.want.add(id);
            }
        }
    }

    private static void saveIndexes() {
        for (Dim dim : DIMS.values()) {
            LodIndex index = dim.index;
            if (index != null) index.save(dim.indexFile);
        }
    }

    public static int peers() {
        return PEERS.size();
    }
}
