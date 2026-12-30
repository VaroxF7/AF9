package com.ashfall.lod.storage;

import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.github.luben.zstd.Zstd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * ZSTD-compressed palette-indexed binary codec for {@link VoxelSection}s.
 *
 * <p>Format (little-endian):
 * <pre>
 *   [0..3]   Magic "ALOD" (0x444F4C41)
 *   [4]      Schema version (1)
 *   [5]      Flags (bit 0 = ZSTD compressed payload, bit 1 = empty section)
 *   [6..7]   Reserved (0)
 *   [8..15]  SectionKey (64-bit)
 *   [16..23] Content XXHash64 (64-bit)
 *   [24..27] Uncompressed payload length (int32)
 *   [28..]   ZSTD-compressed (or raw) palette payload:
 *              int32 paletteSize (N)
 *              long[N] paletteValues
 *              indices: uint8[32768] if N <= 256 else uint16[32768]
 * </pre>
 */
public final class SectionCodec {

    public static final int MAGIC = 0x444F4C41; // "ALOD" LE
    public static final byte SCHEMA_VERSION = 1;
    public static final int HEADER_BYTES = 28;
    public static final int DEFAULT_ZSTD_LEVEL = 3;

    private static final byte FLAG_ZSTD = 1 << 0;
    private static final byte FLAG_EMPTY = 1 << 1;

    private SectionCodec() {}

    public static byte[] encode(VoxelSection section) {
        return encode(section, DEFAULT_ZSTD_LEVEL);
    }

    public static byte[] encode(VoxelSection section, int zstdLevel) {
        long key = section.key();
        long hash = section.contentHash();

        if (section.isEmpty()) {
            ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            header.putInt(MAGIC);
            header.put(SCHEMA_VERSION);
            header.put(FLAG_EMPTY);
            header.putShort((short) 0);
            header.putLong(key);
            header.putLong(hash);
            header.putInt(0);
            return header.array();
        }

        // Build compact palette of unique 64-bit packed voxels in this section
        long[] voxels = section.rawVoxelsUnsafe();
        Map<Long, Integer> paletteMap = new HashMap<>(64);
        long[] palette = new long[Math.min(256, VoxelSection.VOLUME)];
        int paletteSize = 0;

        int[] indices = new int[VoxelSection.VOLUME];
        for (int i = 0; i < VoxelSection.VOLUME; i++) {
            long v = voxels[i];
            Integer idx = paletteMap.get(v);
            if (idx == null) {
                idx = paletteSize;
                if (paletteSize == palette.length) {
                    long[] grown = new long[Math.min(VoxelSection.VOLUME, palette.length * 2)];
                    System.arraycopy(palette, 0, grown, 0, paletteSize);
                    palette = grown;
                }
                palette[paletteSize++] = v;
                paletteMap.put(v, idx);
            }
            indices[i] = idx;
        }

        boolean byteIndices = paletteSize <= 256;
        int rawSize = 4 + (paletteSize * Long.BYTES) + (byteIndices ? VoxelSection.VOLUME : VoxelSection.VOLUME * 2);
        ByteBuffer raw = ByteBuffer.allocate(rawSize).order(ByteOrder.LITTLE_ENDIAN);
        raw.putInt(paletteSize);
        for (int i = 0; i < paletteSize; i++) {
            raw.putLong(palette[i]);
        }
        if (byteIndices) {
            for (int i = 0; i < VoxelSection.VOLUME; i++) {
                raw.put((byte) indices[i]);
            }
        } else {
            for (int i = 0; i < VoxelSection.VOLUME; i++) {
                raw.putShort((short) indices[i]);
            }
        }

        byte[] rawBytes = raw.array();
        byte[] compressed = Zstd.compress(rawBytes, zstdLevel);
        boolean useZstd = compressed.length < rawBytes.length;
        byte[] payload = useZstd ? compressed : rawBytes;

        ByteBuffer out = ByteBuffer.allocate(HEADER_BYTES + payload.length).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(MAGIC);
        out.put(SCHEMA_VERSION);
        out.put(useZstd ? FLAG_ZSTD : (byte) 0);
        out.putShort((short) 0);
        out.putLong(key);
        out.putLong(hash);
        out.putInt(rawSize);
        out.put(payload);
        return out.array();
    }

    public static DecodedSection decode(byte[] encoded) {
        if (encoded == null || encoded.length < HEADER_BYTES) {
            throw new IllegalArgumentException("Encoded section too short: " + (encoded == null ? 0 : encoded.length));
        }
        ByteBuffer buf = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        int magic = buf.getInt();
        if (magic != MAGIC) {
            throw new IllegalArgumentException("Invalid ALOD magic: 0x" + Integer.toHexString(magic));
        }
        byte version = buf.get();
        if (version != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported ALOD schema version: " + version);
        }
        byte flags = buf.get();
        buf.getShort(); // reserved
        long key = buf.getLong();
        long expectedHash = buf.getLong();
        int uncompressedLen = buf.getInt();

        // Validate key level
        int lvl = SectionKey.level(key);
        if (lvl < SectionKey.LEVEL_MIN || lvl > SectionKey.LEVEL_MAX) {
            throw new IllegalArgumentException("Corrupt SectionKey level: " + lvl);
        }

        if ((flags & FLAG_EMPTY) != 0) {
            VoxelSection empty = new VoxelSection(key);
            return new DecodedSection(empty, expectedHash);
        }

        byte[] payload = new byte[encoded.length - HEADER_BYTES];
        buf.get(payload);

        byte[] rawBytes;
        if ((flags & FLAG_ZSTD) != 0) {
            rawBytes = Zstd.decompress(payload, uncompressedLen);
        } else {
            rawBytes = payload;
        }

        ByteBuffer raw = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN);
        int paletteSize = raw.getInt();
        if (paletteSize <= 0 || paletteSize > VoxelSection.VOLUME) {
            throw new IllegalArgumentException("Invalid palette size: " + paletteSize);
        }
        long[] palette = new long[paletteSize];
        for (int i = 0; i < paletteSize; i++) {
            palette[i] = raw.getLong();
        }

        long[] voxels = new long[VoxelSection.VOLUME];
        if (paletteSize <= 256) {
            for (int i = 0; i < VoxelSection.VOLUME; i++) {
                voxels[i] = palette[raw.get() & 0xFF];
            }
        } else {
            for (int i = 0; i < VoxelSection.VOLUME; i++) {
                voxels[i] = palette[raw.getShort() & 0xFFFF];
            }
        }

        VoxelSection section = VoxelSection.fromRawArray(key, voxels);
        if (section.contentHash() != expectedHash) {
            throw new IllegalStateException(
                    "Section XXHash64 mismatch for " + SectionKey.format(key)
                            + ": expected=" + Long.toHexString(expectedHash)
                            + " actual=" + Long.toHexString(section.contentHash()));
        }
        return new DecodedSection(section, expectedHash);
    }

    public static long peekHash(byte[] encoded) {
        if (encoded == null || encoded.length < HEADER_BYTES) {
            return 0L;
        }
        return ByteBuffer.wrap(encoded, 16, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
    }

    public record DecodedSection(VoxelSection section, long verifiedHash) {}
}
