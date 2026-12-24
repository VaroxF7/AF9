package me.cortex.voxy.common.config.compressors;

import me.cortex.voxy.common.util.Mem;
import me.cortex.voxy.common.util.MemoryBuffer;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The packed section form must give back exactly the raw bytes, for every palette size, and read what the plain zstd compressor wrote. */
class PackedZSTDCompressorTest {
    private static final int VOLUME = 32 * 32 * 32;

    /** raw section layout of SaveLoadSystem3: key, metadata (palette size in the low 16 bits), 32768 shorts, palette of longs */
    private static MemoryBuffer raw(long key, int palette, java.util.function.IntUnaryOperator index, Random rnd) {
        MemoryBuffer buffer = new MemoryBuffer(16 + VOLUME * 2 + 8L * palette);
        Mem.memPutLong(buffer.address, key);
        Mem.memPutLong(buffer.address + 8, palette | 0x5500000L);
        for (int i = 0; i < VOLUME; i++) Mem.memPutShort(buffer.address + 16 + 2L * i, (short) index.applyAsInt(i));
        for (int i = 0; i < palette; i++) Mem.memPutLong(buffer.address + 16 + VOLUME * 2L + 8L * i, rnd.nextLong());
        return buffer;
    }

    private static byte[] bytes(MemoryBuffer b) {
        byte[] out = new byte[(int) b.size];
        for (int i = 0; i < out.length; i++) out[i] = Mem.memGetByte(b.address + i);
        return out;
    }

    @Test
    void roundTripsEveryPaletteSize() {
        Random rnd = new Random(7);
        var packedCompressor = new PackedZSTDCompressor(6);
        for (int palette : new int[]{1, 2, 3, 4, 5, 16, 17, 255, 256, 257, 1000, 4096, 65535}) {
            final int n = palette;
            MemoryBuffer in = raw(12345L * palette, n, i -> n == 1 ? 0 : (i % 7 == 0 ? n - 1 : rnd.nextInt(n)), rnd);
            byte[] expected = bytes(in);
            MemoryBuffer stored = packedCompressor.compress(in);
            byte[] copy = bytes(stored);
            MemoryBuffer storedCopy = new MemoryBuffer(copy.length);
            for (int i = 0; i < copy.length; i++) Mem.memPutByte(storedCopy.address + i, copy[i]);
            assertArrayEquals(expected, bytes(packedCompressor.decompress(storedCopy)), "palette of " + palette);
            in.free();
            storedCopy.free();
        }
    }

    @Test
    void readsWhatPlainZstdWrote() {
        Random rnd = new Random(3);
        MemoryBuffer in = raw(99L, 6, i -> (i / 100) % 6, rnd);
        byte[] expected = bytes(in);
        byte[] plain = bytes(new ZSTDCompressor(1).compress(in));
        MemoryBuffer stored = new MemoryBuffer(plain.length);
        for (int i = 0; i < plain.length; i++) Mem.memPutByte(stored.address + i, plain[i]);
        assertArrayEquals(expected, bytes(new PackedZSTDCompressor(6).decompress(stored)));
        in.free();
        stored.free();
    }

    @Test
    void refusesBrokenData() {
        Random rnd = new Random(5);
        MemoryBuffer in = raw(1L, 5, i -> i % 5, rnd);
        byte[] packed = bytes(new PackedZSTDCompressor(6).compress(in));
        MemoryBuffer cut = new MemoryBuffer(packed.length / 2);
        for (int i = 0; i < packed.length / 2; i++) Mem.memPutByte(cut.address + i, packed[i]);
        assertThrows(RuntimeException.class, () -> new PackedZSTDCompressor(6).decompress(cut));
        in.free();
        cut.free();
    }

    /** terrain-like sections (a surface with a few block types, uniform sections above and below): sizes and times, printed */
    @Test
    void sizeAgainstPlainZstd() {
        Random rnd = new Random(11);
        long plain1 = 0, plain3 = 0, packed6 = 0, packed3 = 0, rawTotal = 0;
        long tPlain = 0, tPacked = 0;
        var z1 = new ZSTDCompressor(1);
        var z3 = new ZSTDCompressor(3);
        var p6 = new PackedZSTDCompressor(6);
        var p3 = new PackedZSTDCompressor(3);
        for (int s = 0; s < 200; s++) {
            int kind = s % 4; // 0 uniform, 1 surface, 2 rugged surface with trees, 3 mixed
            int palette = kind == 0 ? 1 : kind == 1 ? 4 : kind == 2 ? 40 : 12;
            double base = rnd.nextDouble() * 20 + 6, slope = rnd.nextDouble() * 0.3;
            MemoryBuffer in = raw(s, palette, i -> {
                if (palette == 1) return 0;
                int x = i & 31, z = (i >> 5) & 31, y = (i >> 10) & 31;
                double h = base + Math.sin(x * 0.2) * 3 + slope * z + (kind == 2 ? rnd.nextInt(3) : 0);
                int layer = y > h ? 0 : (y > h - 1 ? 1 : (y > h - 4 ? 2 : 3));
                if (kind >= 2 && layer == 0 && rnd.nextInt(60) == 0) return 4 + rnd.nextInt(palette - 4);
                return layer % palette;
            }, rnd);
            rawTotal += in.size;
            long t0 = System.nanoTime();
            plain1 += z1.compress(in).size;
            tPlain += System.nanoTime() - t0;
            plain3 += z3.compress(in).size;
            t0 = System.nanoTime();
            packed6 += p6.compress(in).size;
            tPacked += System.nanoTime() - t0;
            packed3 += p3.compress(in).size;
            in.free();
        }
        System.out.printf("synthetic sections: raw %d KB, zstd1 %d KB, zstd3 %d KB, packed zstd3 %d KB, packed zstd6 %d KB; compress time plain1 %d ms, packed6 %d ms%n",
                rawTotal >> 10, plain1 >> 10, plain3 >> 10, packed3 >> 10, packed6 >> 10, tPlain / 1_000_000, tPacked / 1_000_000);
        assertTrue(packed6 <= plain1, "packed form should not be larger than plain zstd level 1");
    }
}
