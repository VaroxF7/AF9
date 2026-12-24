package me.cortex.voxy.common.world;

import java.util.Arrays;

/**
 * Lossless palette form of a section's 32768 voxels, for sections that sit in the secondary cache with nobody using them. A section is 256 KB as a
 * long array but usually holds only a handful of different values: up to 256 of them cost 32 KB plus the palette, up to 4096 cost 64 KB, a section of
 * one single value costs a few bytes. Unpacking is one array walk, far cheaper than loading the section from disk again.
 */
final class SectionPack {
    private static final int MAX_PALETTE = 4096;
    private static final int TABLE = MAX_PALETTE * 2;//open addressing, at most half full

    private final long[] palette;
    private final byte[] small;//null when one value or more than 256
    private final short[] wide;//null unless more than 256 values

    private SectionPack(long[] palette, byte[] small, short[] wide) {
        this.palette = palette;
        this.small = small;
        this.wide = wide;
    }

    private static final class Scratch {
        final long[] keys = new long[TABLE];
        final int[] slots = new int[TABLE];//palette index + 1, 0 = empty
        final long[] palette = new long[MAX_PALETTE];
        final short[] indices = new short[32 * 32 * 32];
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    /** @return the packed form, or null when the data has too many different values to be worth it */
    static SectionPack pack(long[] data) {
        Scratch s = SCRATCH.get();
        Arrays.fill(s.slots, 0);
        int size = 0;
        long last = 0;
        int lastIndex = -1;
        for (int i = 0; i < data.length; i++) {
            long v = data[i];
            if (lastIndex < 0 || v != last) {
                int h = (int) ((v * 0x9E3779B97F4A7C15L) >>> 51);//13 bits = TABLE
                while (s.slots[h] != 0 && s.keys[h] != v) h = (h + 1) & (TABLE - 1);
                if (s.slots[h] == 0) {
                    if (size == MAX_PALETTE) return null;
                    s.keys[h] = v;
                    s.palette[size] = v;
                    s.slots[h] = ++size;
                }
                last = v;
                lastIndex = s.slots[h] - 1;
            }
            s.indices[i] = (short) lastIndex;
        }
        long[] palette = Arrays.copyOf(s.palette, size);
        if (size == 1) return new SectionPack(palette, null, null);
        if (size <= 256) {
            byte[] small = new byte[data.length];
            for (int i = 0; i < data.length; i++) small[i] = (byte) s.indices[i];
            return new SectionPack(palette, small, null);
        }
        return new SectionPack(palette, null, Arrays.copyOf(s.indices, data.length));
    }

    void unpack(long[] into) {
        if (this.small != null) {
            for (int i = 0; i < into.length; i++) into[i] = this.palette[this.small[i] & 0xFF];
        } else if (this.wide != null) {
            for (int i = 0; i < into.length; i++) into[i] = this.palette[this.wide[i]];
        } else {
            Arrays.fill(into, this.palette[0]);
        }
    }
}
