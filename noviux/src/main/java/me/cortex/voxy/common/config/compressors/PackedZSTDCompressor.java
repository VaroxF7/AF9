package me.cortex.voxy.common.config.compressors;

import com.github.luben.zstd.Zstd;
import me.cortex.voxy.common.config.ConfigBuildCtx;
import me.cortex.voxy.common.util.Mem;
import me.cortex.voxy.common.util.MemoryBuffer;
import me.cortex.voxy.common.util.ResizingThreadLocalMemoryBuffer;

/**
 * Stores a section (the raw layout of SaveLoadSystem3: key, metadata, 32768 16-bit palette indices, palette of 64-bit voxels) in a smaller form and then zstd-compresses it:
 * the palette indices are bit-packed to the width the palette needs (none at all for a section of one voxel type) and the palette is stored byte plane by byte plane.
 * The packed bytes are about a quarter of the raw ones before zstd even starts, so zstd works on less and can run at a higher level for the same time.
 * <p>
 * Every stored value starts with a marker byte, so a store written by the plain {@link ZSTDCompressor} (a zstd frame, first byte 0x28) is read as before and
 * the two kinds can sit in one database; sections are rewritten in the new form when they change.
 */
public class PackedZSTDCompressor implements StorageCompressor {
    /** the first byte of a value stored by this class; a zstd frame starts with 0x28 */
    public static final int MARKER = 0xA9;
    private static final int VOLUME = 32 * 32 * 32; // WorldSection.SECTION_VOLUME
    private static final int HEADER = 16;
    private static final int INDICES = VOLUME * 2;
    /** the packed form is never larger than the raw one: header, 16-bit indices at most, palette */
    private static final int MAX_PACKED = HEADER + 4 + INDICES + 65535 * 8;

    private static final ResizingThreadLocalMemoryBuffer SCRATCH = new ResizingThreadLocalMemoryBuffer(32 * 32 * 32 * 8 * 2 + 8 + 1024 /* SectionSerializationStorage.BIGGEST_SERIALIZED_SECTION_SIZE */);
    private static final ResizingThreadLocalMemoryBuffer PACKED = new ResizingThreadLocalMemoryBuffer(MAX_PACKED + 1024);

    private final int level;

    public PackedZSTDCompressor(int level) {
        this.level = level;
    }

    @Override
    public MemoryBuffer compress(MemoryBuffer raw) {
        MemoryBuffer packed = PACKED.get().createUntrackedUnfreeableReference();
        long packedSize = pack(raw.address, raw.size, packed.address);
        var out = SCRATCH.get((int) Zstd.compressBound(packedSize) + 1).createUntrackedUnfreeableReference();
        Mem.memPutByte(out.address, (byte) MARKER);
        var dst = Mem.memByteBuffer(out.address + 1, (int) out.size - 1);
        var src = Mem.memByteBuffer(packed.address, (int) packedSize);
        long size = Zstd.compressDirectByteBuffer(dst, 0, dst.capacity(), src, 0, src.capacity(), this.level);
        if (Zstd.isError(size)) throw new IllegalStateException("zstd compress failed: " + Zstd.getErrorName(size));
        return out.subSize(size + 1);
    }

    @Override
    public MemoryBuffer decompress(MemoryBuffer stored) {
        var out = SCRATCH.get().createUntrackedUnfreeableReference();
        if ((Mem.memGetByte(stored.address) & 0xFF) != MARKER) {
            //written by the plain zstd compressor
            var dst = Mem.memByteBuffer(out.address, (int) out.size);
            var src = Mem.memByteBuffer(stored.address, (int) stored.size);
            long size = Zstd.decompressDirectByteBuffer(dst, 0, dst.capacity(), src, 0, src.capacity());
            if (Zstd.isError(size)) throw new IllegalStateException("zstd decompress failed: " + Zstd.getErrorName(size));
            return out.subSize(size);
        }
        MemoryBuffer packed = PACKED.get().createUntrackedUnfreeableReference();
        var dst = Mem.memByteBuffer(packed.address, (int) packed.size);
        var src = Mem.memByteBuffer(stored.address + 1, (int) stored.size - 1);
        long packedSize = Zstd.decompressDirectByteBuffer(dst, 0, dst.capacity(), src, 0, src.capacity());
        if (Zstd.isError(packedSize)) throw new IllegalStateException("zstd decompress failed: " + Zstd.getErrorName(packedSize));
        long size = unpack(packed.address, packedSize, out.address, out.size);
        return out.subSize(size);
    }

    @Override
    public void close() {
    }

    /** bits needed for a palette index when the palette has {@code n} entries; 0 for one entry */
    static int bitsFor(int n) {
        return n <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(n - 1);
    }

    /**
     * raw: key(8) metadata(8) indices(65536) palette(8n)
     * packed: key(8) metadata(8) palette planes (8 planes of n bytes) packed indices (bits per index from the palette size)
     */
    static long pack(long raw, long rawSize, long packed) {
        long metadata = Mem.memGetLong(raw + 8);
        int n = (int) (metadata & 0xFFFF);
        if (n < 1 || rawSize != HEADER + INDICES + 8L * n) throw new IllegalStateException("section of " + rawSize + " bytes with a palette of " + n);
        Mem.memPutLong(packed, Mem.memGetLong(raw));
        Mem.memPutLong(packed + 8, metadata);
        long palette = raw + HEADER + INDICES;
        long p = packed + HEADER;
        for (int plane = 0; plane < 8; plane++) {
            for (int i = 0; i < n; i++) {
                Mem.memPutByte(p++, Mem.memGetByte(palette + 8L * i + plane));
            }
        }
        int bits = bitsFor(n);
        if (bits != 0) {
            long indices = raw + HEADER;
            long acc = 0;
            int have = 0;
            for (int i = 0; i < VOLUME; i++) {
                acc |= (long) (Mem.memGetShort(indices + 2L * i) & 0xFFFF) << have;
                have += bits;
                while (have >= 8) {
                    Mem.memPutByte(p++, (byte) acc);
                    acc >>>= 8;
                    have -= 8;
                }
            }
            if (have > 0) Mem.memPutByte(p++, (byte) acc);
        }
        return p - packed;
    }

    /** the reverse of {@link #pack}, written to {@code raw}; returns the raw size */
    static long unpack(long packed, long packedSize, long raw, long rawCapacity) {
        if (packedSize < HEADER) throw new IllegalStateException("packed section too short: " + packedSize);
        long metadata = Mem.memGetLong(packed + 8);
        int n = (int) (metadata & 0xFFFF);
        int bits = bitsFor(n);
        long indexBytes = bits == 0 ? 0 : ((long) VOLUME * bits + 7) / 8;
        long rawSize = HEADER + INDICES + 8L * n;
        if (n < 1 || packedSize != HEADER + 8L * n + indexBytes || rawSize > rawCapacity) {
            throw new IllegalStateException("packed section of " + packedSize + " bytes with a palette of " + n);
        }
        Mem.memPutLong(raw, Mem.memGetLong(packed));
        Mem.memPutLong(raw + 8, metadata);
        long palette = raw + HEADER + INDICES;
        long p = packed + HEADER;
        for (int plane = 0; plane < 8; plane++) {
            for (int i = 0; i < n; i++) {
                Mem.memPutByte(palette + 8L * i + plane, Mem.memGetByte(p++));
            }
        }
        long indices = raw + HEADER;
        if (bits == 0) {
            Mem.memSet(indices, 0, INDICES);
        } else {
            long acc = 0;
            int have = 0;
            int mask = (1 << bits) - 1;
            for (int i = 0; i < VOLUME; i++) {
                while (have < bits) {
                    acc |= (long) (Mem.memGetByte(p++) & 0xFF) << have;
                    have += 8;
                }
                int index = (int) acc & mask;
                if (index >= n) throw new IllegalStateException("palette index " + index + " of " + n);
                Mem.memPutShort(indices + 2L * i, (short) index);
                acc >>>= bits;
                have -= bits;
            }
        }
        return rawSize;
    }

    public static class Config extends CompressorConfig {
        public int compressionLevel = 6;

        @Override
        public StorageCompressor build(ConfigBuildCtx ctx) {
            return new PackedZSTDCompressor(this.compressionLevel);
        }

        public static String getConfigTypeName() {
            return "PackedZSTD";
        }
    }
}
