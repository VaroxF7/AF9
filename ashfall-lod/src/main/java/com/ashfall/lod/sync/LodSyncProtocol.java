package com.ashfall.lod.sync;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Binary wire protocol for Ashfall LOD Multiplayer delta synchronization.
 *
 * <p>Pure-Java 25 (zero client/Vulkan dependencies) so both dedicated server and client
 * share identical serialization, wrapped by NeoForge {@code CustomPacketPayload} records.
 */
public final class LodSyncProtocol {

    public static final int PROTOCOL_VERSION = 1;
    public static final int MAX_KNOWN_HASHES_PER_REQUEST = 16_384;
    public static final int MAX_EDITS_PER_DELTA = 4_096;

    private LodSyncProtocol() {}

    /**
     * Handshake exchanged on server join so the client knows whether the server runs
     * {@code ashfall_lod}'s headless daemon or whether to fall back to vanilla client-only mode.
     */
    public record Handshake(int protocolVersion, int serverMaxLodChunks, int serverMaxKbpsPerPlayer) {
        public byte[] encode() {
            ByteBuffer buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(protocolVersion);
            buf.putInt(serverMaxLodChunks);
            buf.putInt(serverMaxKbpsPerPlayer);
            return buf.array();
        }

        public static Handshake decode(byte[] data) {
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            return new Handshake(buf.getInt(), buf.getInt(), buf.getInt());
        }
    }

    /**
     * Client -> Server delta sync request containing view center, radius, 6 frustum planes
     * (24 floats: nx, ny, nz, d), and map of client-known {@code SectionKey -> XXHash64}.
     */
    public record ClientSyncRequest(
            String dimensionId,
            int centerSectionX,
            int centerSectionY,
            int centerSectionZ,
            int radiusSections,
            int maxLodLevel,
            float[] frustumPlanes24,
            Map<Long, Long> knownSectionHashes
    ) {
        public ClientSyncRequest {
            frustumPlanes24 = frustumPlanes24 == null ? new float[24] : Arrays.copyOf(frustumPlanes24, 24);
            knownSectionHashes = knownSectionHashes == null ? Map.of() : Map.copyOf(knownSectionHashes);
        }

        public byte[] encode() {
            byte[] dimBytes = dimensionId.getBytes(StandardCharsets.UTF_8);
            int hashCount = Math.min(knownSectionHashes.size(), MAX_KNOWN_HASHES_PER_REQUEST);
            int size = 2 + dimBytes.length + (5 * 4) + (24 * 4) + 4 + (hashCount * 16);
            ByteBuffer buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
            buf.putShort((short) dimBytes.length);
            buf.put(dimBytes);
            buf.putInt(centerSectionX);
            buf.putInt(centerSectionY);
            buf.putInt(centerSectionZ);
            buf.putInt(radiusSections);
            buf.putInt(maxLodLevel);
            for (int i = 0; i < 24; i++) {
                buf.putFloat(frustumPlanes24[i]);
            }
            buf.putInt(hashCount);
            int written = 0;
            for (Map.Entry<Long, Long> e : knownSectionHashes.entrySet()) {
                if (written >= hashCount) {
                    break;
                }
                buf.putLong(e.getKey());
                buf.putLong(e.getValue());
                written++;
            }
            return buf.array();
        }

        public static ClientSyncRequest decode(byte[] data) {
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int dimLen = buf.getShort() & 0xFFFF;
            byte[] dimBytes = new byte[dimLen];
            buf.get(dimBytes);
            String dim = new String(dimBytes, StandardCharsets.UTF_8);
            int cx = buf.getInt();
            int cy = buf.getInt();
            int cz = buf.getInt();
            int radius = buf.getInt();
            int maxLvl = buf.getInt();
            float[] planes = new float[24];
            for (int i = 0; i < 24; i++) {
                planes[i] = buf.getFloat();
            }
            int hashCount = buf.getInt();
            if (hashCount < 0 || hashCount > MAX_KNOWN_HASHES_PER_REQUEST) {
                throw new IllegalArgumentException("Invalid hashCount in ClientSyncRequest: " + hashCount);
            }
            Map<Long, Long> hashes = new HashMap<>(hashCount);
            for (int i = 0; i < hashCount; i++) {
                long k = buf.getLong();
                long h = buf.getLong();
                hashes.put(k, h);
            }
            return new ClientSyncRequest(dim, cx, cy, cz, radius, maxLvl, planes, hashes);
        }
    }

    /**
     * Server -> Client full section payload (ZSTD-compressed ALOD frame) or tombstone removal.
     */
    public record ServerSectionDelta(
            String dimensionId,
            long sectionKey,
            long versionHash,
            boolean tombstone,
            byte[] encodedSectionPayload
    ) {
        public ServerSectionDelta {
            encodedSectionPayload = encodedSectionPayload == null ? new byte[0] : encodedSectionPayload;
        }

        public int wireByteSize() {
            return 2 + dimensionId.length() + 8 + 8 + 1 + 4 + encodedSectionPayload.length;
        }

        public byte[] encode() {
            byte[] dimBytes = dimensionId.getBytes(StandardCharsets.UTF_8);
            ByteBuffer buf = ByteBuffer.allocate(2 + dimBytes.length + 8 + 8 + 1 + 4 + encodedSectionPayload.length)
                    .order(ByteOrder.LITTLE_ENDIAN);
            buf.putShort((short) dimBytes.length);
            buf.put(dimBytes);
            buf.putLong(sectionKey);
            buf.putLong(versionHash);
            buf.put((byte) (tombstone ? 1 : 0));
            buf.putInt(encodedSectionPayload.length);
            buf.put(encodedSectionPayload);
            return buf.array();
        }

        public static ServerSectionDelta decode(byte[] data) {
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int dimLen = buf.getShort() & 0xFFFF;
            byte[] dimBytes = new byte[dimLen];
            buf.get(dimBytes);
            String dim = new String(dimBytes, StandardCharsets.UTF_8);
            long key = buf.getLong();
            long hash = buf.getLong();
            boolean tombstone = buf.get() != 0;
            int len = buf.getInt();
            byte[] payload = new byte[len];
            buf.get(payload);
            return new ServerSectionDelta(dim, key, hash, tombstone, payload);
        }
    }

    /**
     * Server -> Client live block-edit delta push (avoids resending whole 32x32x32 sections on edits).
     */
    public record ServerBlockEditDelta(
            String dimensionId,
            long sectionKey,
            long newVersionHash,
            List<VoxelEdit> edits
    ) {
        public record VoxelEdit(int localIndex, long newPackedVoxel) {}

        public byte[] encode() {
            byte[] dimBytes = dimensionId.getBytes(StandardCharsets.UTF_8);
            int count = Math.min(edits.size(), MAX_EDITS_PER_DELTA);
            ByteBuffer buf = ByteBuffer.allocate(2 + dimBytes.length + 8 + 8 + 4 + count * 10)
                    .order(ByteOrder.LITTLE_ENDIAN);
            buf.putShort((short) dimBytes.length);
            buf.put(dimBytes);
            buf.putLong(sectionKey);
            buf.putLong(newVersionHash);
            buf.putInt(count);
            for (int i = 0; i < count; i++) {
                VoxelEdit e = edits.get(i);
                buf.putShort((short) (e.localIndex() & 0x7FFF));
                buf.putLong(e.newPackedVoxel());
            }
            return buf.array();
        }

        public static ServerBlockEditDelta decode(byte[] data) {
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int dimLen = buf.getShort() & 0xFFFF;
            byte[] dimBytes = new byte[dimLen];
            buf.get(dimBytes);
            String dim = new String(dimBytes, StandardCharsets.UTF_8);
            long key = buf.getLong();
            long hash = buf.getLong();
            int count = buf.getInt();
            if (count < 0 || count > MAX_EDITS_PER_DELTA) {
                throw new IllegalArgumentException("Invalid edit count: " + count);
            }
            List<VoxelEdit> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int localIdx = buf.getShort() & 0x7FFF;
                long voxel = buf.getLong();
                list.add(new VoxelEdit(localIdx, voxel));
            }
            return new ServerBlockEditDelta(dim, key, hash, list);
        }
    }
}
