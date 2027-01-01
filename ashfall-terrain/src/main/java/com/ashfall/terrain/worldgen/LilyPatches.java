package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameMath;
import net.minecraft.util.Mth;

/**
 * Where floating plants grow: small natural groups (patches) instead of an even sprinkle. The world is cut into jittered
 * cells, a cell may hold one elliptical patch, and inside a patch the pads thin out towards the rim. Pure maths on
 * the block position, so neighbouring chunks agree without sharing state.
 */
public final class LilyPatches {

    private LilyPatches() {}

    public static final int CELL = 13;

    public static final int KIND_LILY = 0;      // vanilla pads
    public static final int KIND_FLOWER = 1;    // TFC-style water lilies with flowers, mixed with pads
    public static final int KIND_DUCKWEED = 2;  // dense duckweed carpet with a few pads

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    private static float unit(long h, int shift) {
        return ((h >>> shift) & 0xFFFF) / 65536.0f;
    }

    /** Smooth value noise in -1..1 on a block position: pure maths, so every chunk and SeedGen agree. */
    private static float vnoise(float x, float z, long salt) {
        int x0 = (int) Math.floor(x);
        int z0 = (int) Math.floor(z);
        float fx = x - x0;
        float fz = z - z0;
        fx = fx * fx * (3.0f - 2.0f * fx);
        fz = fz * fz * (3.0f - 2.0f * fz);
        float a = corner(x0, z0, salt);
        float b = corner(x0 + 1, z0, salt);
        float c = corner(x0, z0 + 1, salt);
        float d = corner(x0 + 1, z0 + 1, salt);
        return Mth.lerp(fz, Mth.lerp(fx, a, b), Mth.lerp(fx, c, d));
    }

    private static float corner(int x, int z, long salt) {
        return unit(mix(x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt), 24) * 2.0f - 1.0f;
    }

    /** The density (0..1) of the strongest patch covering this column and its kind in {@code out[0]}, or 0 when none. */
    public static float density(int x, int z, long salt, int[] out) {
        int cx = Math.floorDiv(x, CELL);
        int cz = Math.floorDiv(z, CELL);
        float best = 0.0f;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int ax = cx + dx;
                int az = cz + dz;
                long h = mix(ax * 0x9E3779B97F4A7C15L ^ az * 0xC2B2AE3D27D4EB4FL ^ salt);
                if (unit(h, 0) > 0.6f) continue; // 60 % of the cells hold a patch
                float px = ax * CELL + CELL * unit(h, 16);
                float pz = az * CELL + CELL * unit(h, 32);
                float rx = 2.2f + 5.0f * unit(h, 48);
                float rz = 2.0f + 4.0f * unit(h >>> 7 | h << 57, 8);
                float ang = unit(h >>> 3, 20) * Mth.PI;
                // ragged outline: the coordinates are bent by two noise scales, so the rim has bays, fingers and
                // drifting islets instead of a clean ellipse or a block outline
                float wx = x + vnoise(x / 3.6f, z / 3.6f, salt ^ 0x51ED27L) * 2.2f + vnoise(x / 1.7f, z / 1.7f, salt ^ 0xA3C1L) * 0.7f;
                float wz = z + vnoise(x / 3.6f + 17.0f, z / 3.6f - 9.0f, salt ^ 0x77B3L) * 2.2f + vnoise(x / 1.7f - 5.0f, z / 1.7f + 3.0f, salt ^ 0x1F2DL) * 0.7f;
                float ox = wx - px;
                float oz = wz - pz;
                float u = (ox * GameMath.cos(ang) + oz * GameMath.sin(ang)) / rx;
                float v = (-ox * GameMath.sin(ang) + oz * GameMath.cos(ang)) / rz;
                float d = u * u + v * v;
                if (d >= 1.0f) continue;
                float dens = 1.0f - d; // 1 at the heart, 0 at the rim: a soft fringe, never a cut-off edge
                // open gaps inside the mat, in irregular clumps
                float gap = vnoise(x / 2.6f + 40.0f, z / 2.6f - 12.0f, salt ^ 0x9AB7L);
                if (gap > 0.35f) dens -= (gap - 0.35f) * 1.4f;
                if (dens <= 0.0f) continue;
                if (dens > best) {
                    best = dens;
                    float k = unit(h, 4);
                    out[0] = k < 0.45f ? KIND_LILY : (k < 0.8f ? KIND_FLOWER : KIND_DUCKWEED);
                }
            }
        }
        return best;
    }
}
