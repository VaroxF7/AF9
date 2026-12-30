package com.ashfall.lod.sync;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.storage.RocksDbSectionStore;
import com.ashfall.lod.storage.SectionCodec;
import com.ashfall.lod.storage.StoragePathResolver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Client-side LOD synchronization controller supporting all three deployment modes:
 * <ol>
 *   <li>{@link Mode#SINGLEPLAYER}: direct local world RocksDB + chunk ingestion + analytical terrain feeder.</li>
 *   <li>{@link Mode#MULTIPLAYER_ASHFALL}: server-hashed local RocksDB cache + ZSTD delta sync protocol.</li>
 *   <li>{@link Mode#MULTIPLAYER_VANILLA_FALLBACK}: automatic fallback when connected to a vanilla/unmodded
 *       server without Ashfall's LOD daemon — ingests received vanilla chunks into local MP cache.</li>
 * </ol>
 */
public final class ClientSyncController implements AutoCloseable {

    public enum Mode {
        SINGLEPLAYER,
        AWAITING_SERVER_HANDSHAKE,
        MULTIPLAYER_ASHFALL,
        MULTIPLAYER_VANILLA_FALLBACK
    }

    private final LodConfig config;
    private final LongSupplier clockMillis;
    private final LodOctree octree = new LodOctree();
    private RocksDbSectionStore localCache;
    private Mode mode;
    private long connectTimeMillis;
    private String activeDimension = "minecraft:overworld";
    private LodSyncProtocol.Handshake serverHandshake;

    public ClientSyncController(LodConfig config) {
        this(config, System::currentTimeMillis);
    }

    public ClientSyncController(LodConfig config, LongSupplier clockMillis) {
        this.config = config;
        this.clockMillis = clockMillis;
        this.mode = Mode.SINGLEPLAYER;
    }

    public void openSingleplayer(Path worldSaveDir, String dimensionId) throws IOException {
        closeStore();
        this.activeDimension = dimensionId;
        this.mode = Mode.SINGLEPLAYER;
        Path dir = StoragePathResolver.resolveWorldDimensionDir(worldSaveDir, dimensionId);
        this.localCache = new RocksDbSectionStore(dir, config.getStorageWriteBufferMb());
    }

    public void openMultiplayer(Path gameDir, String serverAddress, String dimensionId) throws IOException {
        closeStore();
        this.activeDimension = dimensionId;
        this.mode = Mode.AWAITING_SERVER_HANDSHAKE;
        this.connectTimeMillis = clockMillis.getAsLong();
        this.serverHandshake = null;
        Path dir = StoragePathResolver.resolveMultiplayerCacheDir(gameDir, serverAddress, dimensionId);
        this.localCache = new RocksDbSectionStore(dir, config.getStorageWriteBufferMb());
    }

    public void onServerHandshake(LodSyncProtocol.Handshake handshake) {
        if (handshake.protocolVersion() == LodSyncProtocol.PROTOCOL_VERSION) {
            this.serverHandshake = handshake;
            this.mode = Mode.MULTIPLAYER_ASHFALL;
        } else {
            this.mode = Mode.MULTIPLAYER_VANILLA_FALLBACK;
        }
    }

    /**
     * Polls handshake timeout; if a remote server never answers with an Ashfall handshake,
     * transparently transitions to {@link Mode#MULTIPLAYER_VANILLA_FALLBACK}.
     */
    public Mode tickHandshakeTimeout() {
        if (mode == Mode.AWAITING_SERVER_HANDSHAKE) {
            long elapsed = clockMillis.getAsLong() - connectTimeMillis;
            if (elapsed >= config.getVanillaFallbackHandshakeTimeoutMs()) {
                mode = Mode.MULTIPLAYER_VANILLA_FALLBACK;
            }
        }
        return mode;
    }

    public Mode mode() {
        return mode;
    }

    public LodOctree octree() {
        return octree;
    }

    public Optional<LodSyncProtocol.Handshake> serverHandshake() {
        return Optional.ofNullable(serverHandshake);
    }

    /**
     * Builds a {@link LodSyncProtocol.ClientSyncRequest} populated with all currently cached local
     * section XXHash64 digests so the server only transmits missing or modified sections.
     */
    public LodSyncProtocol.ClientSyncRequest buildSyncRequest(
            int centerSectionX,
            int centerSectionY,
            int centerSectionZ,
            int radiusSections,
            int maxLodLevel,
            float[] frustumPlanes24
    ) {
        Map<Long, Long> knownHashes = new HashMap<>();
        for (VoxelSection s : octree.allSections()) {
            knownHashes.put(s.key(), s.contentHash());
        }
        return new LodSyncProtocol.ClientSyncRequest(
                activeDimension,
                centerSectionX,
                centerSectionY,
                centerSectionZ,
                radiusSections,
                maxLodLevel,
                frustumPlanes24,
                knownHashes
        );
    }

    /**
     * Applies an authoritative {@link LodSyncProtocol.ServerSectionDelta} to the client octree
     * and persists it in the server-hashed RocksDB cache.
     */
    public void applyServerSectionDelta(LodSyncProtocol.ServerSectionDelta delta) throws IOException {
        if (delta.tombstone()) {
            octree.removeSection(delta.sectionKey());
            if (localCache != null) {
                localCache.deleteSection(delta.sectionKey());
            }
            return;
        }
        SectionCodec.DecodedSection decoded = SectionCodec.decode(delta.encodedSectionPayload());
        octree.putSection(decoded.section());
        if (localCache != null) {
            localCache.putEncodedSection(delta.sectionKey(), delta.encodedSectionPayload(), decoded.verifiedHash());
        }
    }

    /**
     * Applies a live {@link LodSyncProtocol.ServerBlockEditDelta} to an existing client section.
     *
     * @return {@code true} if the section existed locally and its updated hash matches the server;
     *         {@code false} if a full section resync is needed.
     */
    public boolean applyServerBlockEditDelta(LodSyncProtocol.ServerBlockEditDelta delta) throws IOException {
        VoxelSection section = octree.getSection(delta.sectionKey());
        if (section == null && localCache != null) {
            Optional<VoxelSection> loaded = localCache.getSection(delta.sectionKey());
            if (loaded.isPresent()) {
                section = loaded.get();
                octree.putSection(section);
            }
        }
        if (section == null) {
            return false;
        }
        for (LodSyncProtocol.ServerBlockEditDelta.VoxelEdit edit : delta.edits()) {
            section.setByIndex(edit.localIndex(), edit.newPackedVoxel());
        }
        boolean hashMatches = section.contentHash() == delta.newVersionHash();
        if (hashMatches && localCache != null) {
            localCache.putSection(section);
        }
        return hashMatches;
    }

    /**
     * Ingests a locally received chunk section (used in Singleplayer AND Vanilla MP fallback mode).
     */
    public Set<Long> ingestLocalSection(VoxelSection section) throws IOException {
        octree.putSection(section);
        Set<Long> ancestors = octree.propagateSectionUp(section.key());
        if (localCache != null) {
            localCache.putSection(section);
            for (long key : ancestors) {
                VoxelSection parent = octree.getSection(key);
                if (parent != null) {
                    localCache.putSection(parent);
                }
            }
        }
        return ancestors;
    }

    private void closeStore() {
        if (localCache != null) {
            localCache.close();
            localCache = null;
        }
    }

    @Override
    public void close() {
        closeStore();
    }
}
