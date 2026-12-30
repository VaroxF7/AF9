package com.ashfall.lod.sync;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.storage.RocksDbSectionStore;
import com.ashfall.lod.storage.SectionCodec;
import com.ashfall.lod.storage.StoragePathResolver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Headless server-side LOD daemon — strictly dedicated-server safe (ZERO client/Vulkan imports).
 *
 * <p>Manages per-dimension {@link LodOctree}s and {@link RocksDbSectionStore}s, computes hash-based
 * diffs against incoming {@link LodSyncProtocol.ClientSyncRequest}s, streams missing/changed sections
 * prioritized by frustum and distance under {@link BandwidthThrottler} caps, and pushes live
 * block-edit deltas to subscribed players.
 */
public final class ServerLodDaemon implements AutoCloseable {

    private final Path worldSaveDir;
    private final LodConfig config;
    private final BandwidthThrottler throttler;

    private final ConcurrentHashMap<String, DimensionState> dimensions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PlayerSyncSession> sessions = new ConcurrentHashMap<>();

    public ServerLodDaemon(Path worldSaveDir, LodConfig config) {
        this(worldSaveDir, config, new BandwidthThrottler(config.getMaxKbpsPerPlayer()));
    }

    public ServerLodDaemon(Path worldSaveDir, LodConfig config, BandwidthThrottler throttler) {
        this.worldSaveDir = worldSaveDir;
        this.config = config;
        this.throttler = throttler;
    }

    public LodSyncProtocol.Handshake createHandshake() {
        return new LodSyncProtocol.Handshake(
                LodSyncProtocol.PROTOCOL_VERSION,
                config.getLodRenderDistanceChunks(),
                config.getMaxKbpsPerPlayer()
        );
    }

    public DimensionState getOrOpenDimension(String dimensionId) throws IOException {
        DimensionState existing = dimensions.get(dimensionId);
        if (existing != null) {
            return existing;
        }
        Path dir = StoragePathResolver.resolveWorldDimensionDir(worldSaveDir, dimensionId);
        RocksDbSectionStore store = new RocksDbSectionStore(dir, config.getStorageWriteBufferMb());
        DimensionState created = new DimensionState(dimensionId, new LodOctree(), store);
        DimensionState prev = dimensions.putIfAbsent(dimensionId, created);
        if (prev != null) {
            store.close();
            return prev;
        }
        return created;
    }

    /**
     * Ingests a full L0 section (e.g. from chunk load), propagates L1..L4 mips, and persists all
     * modified sections atomically into RocksDB.
     */
    public Set<Long> ingestSection(String dimensionId, VoxelSection section) throws IOException {
        DimensionState dim = getOrOpenDimension(dimensionId);
        dim.octree.putSection(section);
        Set<Long> ancestors = dim.octree.propagateSectionUp(section.key());

        List<VoxelSection> toPersist = new ArrayList<>(1 + ancestors.size());
        toPersist.add(section);
        for (long key : ancestors) {
            VoxelSection parent = dim.octree.getSection(key);
            if (parent != null) {
                toPersist.add(parent);
            }
        }
        dim.store.putBatch(toPersist);
        return ancestors;
    }

    /**
     * Applies a live block edit on the server, propagates mips up to L4, persists changes, and
     * builds live {@link LodSyncProtocol.ServerBlockEditDelta} packets for every subscribed player in range.
     */
    public Map<String, List<LodSyncProtocol.ServerBlockEditDelta>> applyLiveBlockEdit(
            String dimensionId,
            int blockX,
            int blockY,
            int blockZ,
            long newPackedVoxel
    ) throws IOException {
        DimensionState dim = getOrOpenDimension(dimensionId);
        Set<Long> modifiedKeys = dim.octree.setBlockAndPropagate(blockX, blockY, blockZ, newPackedVoxel);
        if (modifiedKeys.isEmpty()) {
            return Map.of();
        }

        List<VoxelSection> toPersist = new ArrayList<>(modifiedKeys.size());
        List<LodSyncProtocol.ServerBlockEditDelta> deltas = new ArrayList<>(modifiedKeys.size());

        for (long key : modifiedKeys) {
            VoxelSection sec = dim.octree.getSection(key);
            if (sec == null) {
                continue;
            }
            toPersist.add(sec);
            int lvl = SectionKey.level(key);
            int lx = (blockX >>> lvl) & SectionKey.SECTION_MASK;
            int ly = (blockY >>> lvl) & SectionKey.SECTION_MASK;
            int lz = (blockZ >>> lvl) & SectionKey.SECTION_MASK;
            int localIdx = VoxelSection.index(lx, ly, lz);
            long updatedVoxel = sec.getByIndex(localIdx);
            deltas.add(new LodSyncProtocol.ServerBlockEditDelta(
                    dimensionId,
                    key,
                    sec.contentHash(),
                    List.of(new LodSyncProtocol.ServerBlockEditDelta.VoxelEdit(localIdx, updatedVoxel))
            ));
        }
        dim.store.putBatch(toPersist);

        Map<String, List<LodSyncProtocol.ServerBlockEditDelta>> perPlayer = new ConcurrentHashMap<>();
        for (PlayerSyncSession session : sessions.values()) {
            if (dimensionId.equals(session.dimensionId)) {
                perPlayer.put(session.playerId, deltas);
            }
        }
        return perPlayer;
    }

    /**
     * Handles an incoming {@link LodSyncProtocol.ClientSyncRequest}: compares server hashes
     * against client-known hashes and enqueues ONLY missing or changed sections ordered by
     * frustum + distance priority.
     */
    public int handleSyncRequest(String playerId, LodSyncProtocol.ClientSyncRequest request) throws IOException {
        DimensionState dim = getOrOpenDimension(request.dimensionId());
        PlayerSyncSession session = sessions.computeIfAbsent(playerId, PlayerSyncSession::new);

        synchronized (session) {
            session.dimensionId = request.dimensionId();
            session.pendingQueue.clear();

            Map<Long, Long> known = request.knownSectionHashes();
            int maxLvl = Math.min(SectionKey.LEVEL_MAX, Math.max(0, request.maxLodLevel()));
            int radius = Math.max(1, request.radiusSections());

            for (VoxelSection sec : dim.octree.allSections()) {
                long key = sec.key();
                int lvl = SectionKey.level(key);
                if (lvl > maxLvl) {
                    continue;
                }
                int shiftedCenterX = request.centerSectionX() >> lvl;
                int shiftedCenterY = request.centerSectionY() >> lvl;
                int shiftedCenterZ = request.centerSectionZ() >> lvl;
                int dx = Math.abs(SectionKey.x(key) - shiftedCenterX);
                int dy = Math.abs(SectionKey.y(key) - shiftedCenterY);
                int dz = Math.abs(SectionKey.z(key) - shiftedCenterZ);
                if (dx > radius || dz > radius || dy > radius) {
                    continue;
                }

                long serverHash = sec.contentHash();
                Long clientHash = known.get(key);
                if (clientHash != null && clientHash == serverHash) {
                    continue; // Client already has exact up-to-date section!
                }

                double prio = SectionPrioritizer.computePriority(
                        key,
                        request.centerSectionX(),
                        request.centerSectionY(),
                        request.centerSectionZ(),
                        request.frustumPlanes24()
                );
                session.pendingQueue.add(new QueuedSection(key, serverHash, prio));
            }
            return session.pendingQueue.size();
        }
    }

    /**
     * Drains as many prioritized {@link LodSyncProtocol.ServerSectionDelta} packets for {@code playerId}
     * as allowed by {@link BandwidthThrottler} right now.
     */
    public List<LodSyncProtocol.ServerSectionDelta> drainThrottledDeltas(String playerId, int maxPackets)
            throws IOException {
        PlayerSyncSession session = sessions.get(playerId);
        if (session == null) {
            return List.of();
        }
        DimensionState dim = dimensions.get(session.dimensionId);
        if (dim == null) {
            return List.of();
        }

        List<LodSyncProtocol.ServerSectionDelta> out = new ArrayList<>();
        synchronized (session) {
            while (out.size() < maxPackets && !session.pendingQueue.isEmpty()) {
                QueuedSection next = session.pendingQueue.peek();
                Optional<byte[]> encodedOpt = dim.store.getEncodedSection(next.sectionKey);
                byte[] payload;
                boolean tombstone;
                if (encodedOpt.isPresent()) {
                    payload = encodedOpt.get();
                    tombstone = false;
                } else {
                    VoxelSection inMem = dim.octree.getSection(next.sectionKey);
                    if (inMem != null) {
                        payload = SectionCodec.encode(inMem);
                        tombstone = false;
                    } else {
                        payload = new byte[0];
                        tombstone = true;
                    }
                }

                LodSyncProtocol.ServerSectionDelta delta = new LodSyncProtocol.ServerSectionDelta(
                        session.dimensionId, next.sectionKey, next.versionHash, tombstone, payload
                );
                if (!throttler.tryConsume(playerId, delta.wireByteSize())) {
                    break; // Respect maxKbpsPerPlayer cap
                }
                session.pendingQueue.poll();
                out.add(delta);
            }
        }
        return out;
    }

    public void onPlayerDisconnect(String playerId) {
        sessions.remove(playerId);
        throttler.removePlayer(playerId);
    }

    @Override
    public void close() {
        sessions.clear();
        for (DimensionState dim : dimensions.values()) {
            dim.store.close();
        }
        dimensions.clear();
    }

    public record DimensionState(String dimensionId, LodOctree octree, RocksDbSectionStore store) {}

    private record QueuedSection(long sectionKey, long versionHash, double priority) {}

    private static final class PlayerSyncSession {
        final String playerId;
        String dimensionId = "minecraft:overworld";
        final PriorityQueue<QueuedSection> pendingQueue =
                new PriorityQueue<>(Comparator.comparingDouble(QueuedSection::priority));

        PlayerSyncSession(String playerId) {
            this.playerId = playerId;
        }
    }
}
