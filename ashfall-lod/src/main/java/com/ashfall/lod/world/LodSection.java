package com.ashfall.lod.world;

import com.github.luben.zstd.Zstd;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One 32x32x32 block of LOD voxels, held as a palette plus one index per voxel.
 *
 * <p>Every access goes through {@link #lock}. {@link LodWorld} owns the sections and their life in memory.
 */
final class LodSection {

    static final int SIZE = 32;
    static final int VOLUME = SIZE * SIZE * SIZE;
    private static final byte FORMAT = 1;
    private static final int NARROW = 256;
    private static final int WIDE = 1 << 16;

    final long key;
    final ReentrantLock lock = new ReentrantLock();
    volatile long lastUse;
    /** Changed since it was last written to the database. Guarded by {@link #lock}. */
    boolean dirty;
    /** Dropped from memory; whoever still holds it must fetch the section again. Guarded by {@link #lock}. */
    boolean evicted;

    private long[] palette;
    private int paletteSize;
    private Long2IntOpenHashMap lookup;
    private byte[] narrow;
    private short[] wide;
    private int drawn;

    LodSection(long key) {
        this.key = key;
        this.palette = new long[] {LodVoxel.OPEN_AIR};
        this.paletteSize = 1;
    }

    /** Index of a voxel: y is the slowest axis, x the fastest. */
    static int index(int x, int y, int z) {
        return y << 10 | z << 5 | x;
    }

    long get(int index) {
        if (narrow != null) {
            return palette[narrow[index] & 0xFF];
        }
        return wide != null ? palette[wide[index] & 0xFFFF] : palette[0];
    }

    boolean set(int index, long voxel) {
        long old = get(index);
        if (old == voxel) {
            return false;
        }
        int slot = slot(voxel);
        if (wide != null) {
            wide[index] = (short) slot;
        } else {
            narrow[index] = (byte) slot;
        }
        drawn += (LodVoxel.model(voxel) != 0 ? 1 : 0) - (LodVoxel.model(old) != 0 ? 1 : 0);
        dirty = true;
        return true;
    }

    /** @return whether at least one voxel is not air */
    boolean hasBlocks() {
        return drawn > 0;
    }

    void copyTo(long[] out) {
        if (narrow != null) {
            for (int i = 0; i < VOLUME; i++) {
                out[i] = palette[narrow[i] & 0xFF];
            }
        } else if (wide != null) {
            for (int i = 0; i < VOLUME; i++) {
                out[i] = palette[wide[i] & 0xFFFF];
            }
        } else {
            Arrays.fill(out, 0, VOLUME, palette[0]);
        }
    }

    private int slot(long voxel) {
        if (lookup == null) {
            lookup = new Long2IntOpenHashMap(Math.max(16, paletteSize * 2));
            lookup.defaultReturnValue(-1);
            for (int i = 0; i < paletteSize; i++) {
                lookup.put(palette[i], i);
            }
        }
        int slot = lookup.get(voxel);
        if (slot >= 0) {
            if (narrow == null && wide == null) {
                narrow = new byte[VOLUME];
            }
            return slot;
        }
        if (paletteSize == WIDE) {
            compact();
            return slot(voxel);
        }
        if (narrow == null && wide == null) {
            narrow = new byte[VOLUME];
        } else if (narrow != null && paletteSize == NARROW) {
            wide = new short[VOLUME];
            for (int i = 0; i < VOLUME; i++) {
                wide[i] = (short) (narrow[i] & 0xFF);
            }
            narrow = null;
        }
        if (paletteSize == palette.length) {
            palette = Arrays.copyOf(palette, palette.length * 2);
        }
        palette[paletteSize] = voxel;
        lookup.put(voxel, paletteSize);
        return paletteSize++;
    }

    /** Drops palette entries that no voxel uses any more. */
    private void compact() {
        if (narrow == null && wide == null) {
            return;
        }
        int[] remap = new int[paletteSize];
        Arrays.fill(remap, -1);
        long[] used = new long[Math.min(paletteSize, VOLUME)];
        int count = 0;
        int[] slots = new int[VOLUME];
        for (int i = 0; i < VOLUME; i++) {
            int slot = narrow != null ? narrow[i] & 0xFF : wide[i] & 0xFFFF;
            if (remap[slot] < 0) {
                used[count] = palette[slot];
                remap[slot] = count++;
            }
            slots[i] = remap[slot];
        }
        palette = Arrays.copyOf(used, count);
        paletteSize = count;
        lookup = null;
        narrow = null;
        wide = null;
        if (count > NARROW) {
            wide = new short[VOLUME];
            for (int i = 0; i < VOLUME; i++) {
                wide[i] = (short) slots[i];
            }
        } else if (count > 1) {
            narrow = new byte[VOLUME];
            for (int i = 0; i < VOLUME; i++) {
                narrow[i] = (byte) slots[i];
            }
        }
    }

    int memoryBytes() {
        int bytes = 160 + palette.length * 8;
        if (lookup != null) {
            bytes += paletteSize * 24;
        }
        return bytes + (narrow != null ? VOLUME : 0) + (wide != null ? VOLUME * 2 : 0);
    }

    byte[] encode() {
        compact();
        lookup = null;
        int width = narrow != null ? 1 : wide != null ? 2 : 0;
        ByteBuffer raw = ByteBuffer.allocate(4 + paletteSize * 8 + VOLUME * width).order(ByteOrder.LITTLE_ENDIAN);
        raw.putInt(paletteSize);
        for (int i = 0; i < paletteSize; i++) {
            raw.putLong(palette[i]);
        }
        if (width == 1) {
            raw.put(narrow);
        } else if (width == 2) {
            raw.asShortBuffer().put(wide);
        }
        byte[] packed = Zstd.compress(raw.array(), 1);
        return ByteBuffer.allocate(5 + packed.length).order(ByteOrder.LITTLE_ENDIAN)
                .put(FORMAT).putInt(raw.capacity()).put(packed).array();
    }

    static LodSection decode(long key, byte[] encoded) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (encoded.length < 6 || in.get() != FORMAT) {
            throw new IOException("Unknown LOD section format");
        }
        int size = in.getInt();
        if (size < 12 || size > 4 + VOLUME * 10) {
            throw new IOException("Damaged LOD section: raw size " + size);
        }
        byte[] raw = new byte[size];
        long read = Zstd.decompressByteArray(raw, 0, size, encoded, 5, encoded.length - 5);
        if (Zstd.isError(read) || read != size) {
            throw new IOException("Damaged LOD section: cannot unpack it");
        }
        ByteBuffer data = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int count = data.getInt();
        int width = count > NARROW ? 2 : count > 1 ? 1 : 0;
        if (count < 1 || count > VOLUME || size != 4 + count * 8 + VOLUME * width) {
            throw new IOException("Damaged LOD section: " + count + " palette entries in " + size + " bytes");
        }
        LodSection section = new LodSection(key);
        section.palette = new long[count];
        section.paletteSize = count;
        for (int i = 0; i < count; i++) {
            section.palette[i] = data.getLong();
        }
        if (width == 1) {
            section.narrow = new byte[VOLUME];
            data.get(section.narrow);
        } else if (width == 2) {
            section.wide = new short[VOLUME];
            data.asShortBuffer().get(section.wide);
        }
        int drawn = 0;
        for (int i = 0; i < VOLUME; i++) {
            int slot = width == 1 ? section.narrow[i] & 0xFF : width == 2 ? section.wide[i] & 0xFFFF : 0;
            if (slot >= count) {
                throw new IOException("Damaged LOD section: palette index out of range");
            }
            if (LodVoxel.model(section.palette[slot]) != 0) {
                drawn++;
            }
        }
        section.drawn = drawn;
        return section;
    }
}
