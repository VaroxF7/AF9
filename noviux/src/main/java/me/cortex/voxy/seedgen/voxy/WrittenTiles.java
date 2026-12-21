package me.cortex.voxy.seedgen.voxy;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/** Which tiles of 8 x 8 chunks are stored, and from which level of detail up. */
final class WrittenTiles {
    /** tiles along one side of a patch */
    private static final int SIDE = 32;
    private final ConcurrentHashMap<Long, Patch> patches = new ConcurrentHashMap<>();

    private static final class Patch {
        /** per tile the finest level that is stored plus one, 0 for none */
        private final byte[] levels = new byte[SIDE * SIDE];
        private volatile int held;
    }

    interface Tiles {
        void accept(int tileX, int tileZ, int level);
    }

    /** the tile is stored from {@code level} up; what was stored before stays */
    void wrote(int tileX, int tileZ, int level) {
        Patch patch = this.patches.computeIfAbsent(patchOf(tileX, tileZ), fresh -> new Patch());
        int index = within(tileX, tileZ);
        synchronized (patch) {
            byte held = patch.levels[index];
            if (held == 0) patch.held++;
            else if (held - 1 <= level) return;
            patch.levels[index] = (byte) (level + 1);
        }
    }

    /** the finest level the tile is stored with, {@code unwritten} when it is not */
    int levelOf(int tileX, int tileZ, int unwritten) {
        Patch patch = this.patches.get(patchOf(tileX, tileZ));
        byte written = patch == null ? 0 : patch.levels[within(tileX, tileZ)];
        return written == 0 ? unwritten : written - 1;
    }

    boolean holds(int tileX, int tileZ) {
        return this.levelOf(tileX, tileZ, -1) >= 0;
    }

    boolean patchFull(int tileX, int tileZ) {
        Patch patch = this.patches.get(patchOf(tileX, tileZ));
        return patch != null && patch.held == patch.levels.length;
    }

    boolean isEmpty() {
        return this.patches.isEmpty();
    }

    /** some of the tiles, at most {@code most} */
    void some(int most, Tiles sink) {
        int given = 0;
        for (var entry : this.patches.entrySet()) {
            byte[] levels = entry.getValue().levels;
            for (int i = 0; i < levels.length; i += 37) {
                if (levels[i] == 0) continue;
                sink.accept((int) (entry.getKey() >> 32) * SIDE + i % SIDE, (int) (long) entry.getKey() * SIDE + i / SIDE, levels[i] - 1);
                if (++given == most) return;
            }
        }
    }

    void write(DataOutput out) throws IOException {
        var all = this.patches.entrySet().toArray(new java.util.Map.Entry[0]);
        out.writeInt(all.length);
        for (var entry : all) {
            out.writeLong((Long) entry.getKey());
            out.write(((Patch) entry.getValue()).levels);
        }
    }

    static WrittenTiles read(DataInput in) throws IOException {
        WrittenTiles tiles = new WrittenTiles();
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            long key = in.readLong();
            Patch patch = new Patch();
            in.readFully(patch.levels);
            int held = 0;
            for (byte level : patch.levels) {
                if (level < 0 || level > 16) throw new IOException("level " + level);
                if (level != 0) held++;
            }
            patch.held = held;
            tiles.patches.put(key, patch);
        }
        return tiles;
    }

    private static long patchOf(int tileX, int tileZ) {
        return (long) Math.floorDiv(tileX, SIDE) << 32 | Math.floorDiv(tileZ, SIDE) & 0xFFFFFFFFL;
    }

    private static int within(int tileX, int tileZ) {
        return Math.floorMod(tileZ, SIDE) * SIDE + Math.floorMod(tileX, SIDE);
    }
}
