package com.ashfall.terrain.worldgen;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/**
 * One landmass of the Arctic: the ground height and the thickness of its glacier ice on a grid of 1024 x 1024 points. The maps were made with
 * Sprez's Realistic Terrain Generator (LGPL-3.0-only) from its own continent "The Arctic"; {@code docs/ashfall_terrain-arctic-credits.md} says how.
 *
 * <p>File format ({@code ashfall_terrain/arctic/arctic_N.nam}): "NAM1", the grid size and the height unit's divisor as shorts, then deflated the low bytes and
 * the high bytes of the heights and of the ice, each value as the zigzag-coded difference to the one its left, upper and upper left neighbours predict.
 */
final class TerraArcticMap {
    /** Grid points along one side. */
    static final int SIZE = 1024;
    /** How many different landmasses there are. */
    static final int COUNT = 5;

    /** Eighths of a block over the sea level. */
    private final short[] height;
    /** Halves of a block of ice. */
    private final byte[] ice;

    private TerraArcticMap(short[] height, byte[] ice) {
        this.height = height;
        this.ice = ice;
    }

    private static final TerraArcticMap[] MAPS = new TerraArcticMap[COUNT];

    /** The landmass with this number, read from the mod's files the first time it is asked for. */
    static TerraArcticMap get(int index) {
        synchronized (MAPS) {
            TerraArcticMap map = MAPS[index];
            if (map == null) {
                try {
                    MAPS[index] = map = read("/ashfall_terrain/arctic/arctic_" + index + ".nam");
                } catch (IOException e) {
                    throw new IllegalStateException("Terra's Arctic map " + index + " cannot be read", e);
                }
            }
            return map;
        }
    }

    private static TerraArcticMap read(String path) throws IOException {
        try (InputStream file = TerraArcticMap.class.getResourceAsStream(path)) {
            if (file == null) throw new IOException("missing " + path);
            DataInputStream head = new DataInputStream(file);
            if (head.readInt() != 0x4E414D31 || head.readShort() != SIZE || head.readShort() != 8) throw new IOException("not an Arctic map: " + path);
            byte[] raw = new InflaterInputStream(file).readAllBytes();
            int count = SIZE * SIZE;
            if (raw.length != 4 * count) throw new IOException("short Arctic map: " + path);
            short[] height = new short[count];
            byte[] ice = new byte[count];
            int[] h = decode(raw, 0, count);
            int[] t = decode(raw, 2 * count, count);
            for (int i = 0; i < count; i++) {
                height[i] = (short) h[i];
                ice[i] = (byte) t[i];
            }
            return new TerraArcticMap(height, ice);
        }
    }

    private static int[] decode(byte[] raw, int at, int count) {
        int[] v = new int[count];
        for (int i = 0; i < count; i++) {
            int code = (raw[at + i] & 0xFF) | (raw[at + count + i] & 0xFF) << 8;
            int x = i % SIZE;
            int left = x > 0 ? v[i - 1] : 0;
            int up = i >= SIZE ? v[i - SIZE] : 0;
            int corner = x > 0 && i >= SIZE ? v[i - SIZE - 1] : 0;
            v[i] = left + up - corner + ((code >>> 1) ^ -(code & 1));
        }
        return v;
    }

    /** The ground height at a grid point in blocks over the sea level (points off the grid read its edge, which is open sea). */
    float height(int x, int z) {
        return height[index(x, z)] * 0.125f;
    }

    /** The thickness of the glacier ice at a grid point in blocks. */
    float ice(int x, int z) {
        return (ice[index(x, z)] & 0xFF) * 0.5f;
    }

    private static int index(int x, int z) {
        return Math.max(0, Math.min(SIZE - 1, z)) * SIZE + Math.max(0, Math.min(SIZE - 1, x));
    }
}
