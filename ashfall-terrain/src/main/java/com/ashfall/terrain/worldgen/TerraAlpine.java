package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Pointed alpine massifs for the Emerald Mountains (Janne's reference: one big pyramidal peak with ridge spines running down it, forking
 * gullies between the spines, snow bowls, flat-topped weathered rock ridges, calm lower slopes).
 *
 * <p>Pure function of (noise, x, z): a jittered grid of massif centres, each a pointed cone whose reach is modulated by a few radial spines
 * (arêtes); between the spines the gullies run down the fall line, their number doubling with the distance from the summit (so they fork); the
 * crest of every spine is flat across; steep, high rock gets broken strata ledges and loose rubble. All lengths are in the same warped space
 * as {@link TerraMountains#emeraldRidges} gets (the real position divided by the range widening of 1.6). Mirrored line for line in mountains.cl.
 */
final class TerraAlpine {

    private TerraAlpine() {}

    /** Nominal height (blocks) of a shape value of 1.0, only used to give the ledges and rubble a size in blocks. */
    static final float NOMINAL = 300.0f;

    static final float CELL = 940.0f, REACH = 450.0f, PEAK_POWER = 1.8f, SPINE_K = 4.0f, PRESENT = 0.85f;
    static final float CELL2 = 325.0f, REACH2 = 206.0f, POWER2 = 1.3f, PRESENT2 = 0.65f, SPINE_K2 = 4.0f;
    static final float GULLY_DEPTH = 44.0f / 285.0f;
    static final float CREST0 = 0.35f, CREST1 = 0.65f, SPINE_FLAT = 0.7f;
    // the lower slopes stay calm: gullies, ledges and rubble only grow in higher up (Janne 2026-12-20)
    static final float CALM0 = 0.12f, CALM1 = 0.40f;
    static final float LEDGE_ALT0 = 0.14f, LEDGE_ALT1 = 0.30f, RUBBLE_ALT0 = 0.25f, RUBBLE_ALT1 = 0.50f;
    static final float WEATHER = 0.4f;

    // Ruby Ranges (variant 1, Janne 2026-12-24: the pre-emerald range type, spiky ridged peaks on many spines, lower than the Emerald massifs):
    // smaller massifs set closer together, a sharper cone, more spines, deeper gullies, rougher weathering
    static final float R_CELL = 440.0f, R_REACH = 270.0f, R_PEAK_POWER = 1.15f, R_SPINE_K = 6.0f, R_PRESENT = 0.95f;
    static final float R_CELL2 = 180.0f, R_REACH2 = 120.0f, R_POWER2 = 1.1f, R_PRESENT2 = 0.8f, R_SPINE_K2 = 6.0f;
    static final float R_GULLY_DEPTH = 58.0f / 285.0f, R_WEATHER = 0.55f;

    private static float smooth(float e0, float e1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - e0) / (e1 - e0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static int hash(int a, int b, int s) {
        int h = a * 374761393 + b * 668265263 + s * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    /** 0..1 from a hash. */
    private static float unit(int a, int b, int s) {
        return (hash(a, b, s) & 0xffff) / 65535.0f;
    }

    /**
     * The massif field at (x, z): the max over the 3x3 neighbouring cells of the cone profile with spines and gullies. out[0] = the height
     * (0..1, the gullies already cut in), out[1] = the crest weight of the gullies (1 on a flat ridge top, 0 in a gully).
     */
    private static void massifs(NoiseGenerator n, float px0, float pz0, float cell, float reach, float power, float present, float spineK,
            boolean gullies, float gullyDepth, int seed, float[] out) {
        float x = px0 + n.noise2(px0 / 190.0f + 7.0f, pz0 / 190.0f - 3.0f) * 70.0f;
        float z = pz0 + n.noise2(px0 / 190.0f - 51.0f, pz0 / 190.0f + 19.0f) * 70.0f;
        int ci = (int) Math.floor(x / cell);
        int cj = (int) Math.floor(z / cell);
        float gw1 = gullies ? n.noise2(px0 / 44.0f + 13.0f, pz0 / 44.0f - 29.0f) * 2.2f : 0.0f;
        float gw2 = gullies ? n.noise2(px0 / 17.0f - 71.0f, pz0 / 17.0f + 41.0f) * 2.2f : 0.0f;
        float best = 0.0f, bestCrest = 0.0f;
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                int gi = ci + di, gj = cj + dj;
                if (unit(gi, gj, seed + 14) >= present) continue;
                float cx = (gi + 0.25f + 0.5f * unit(gi, gj, seed + 11)) * cell;
                float cz = (gj + 0.25f + 0.5f * unit(gi, gj, seed + 12)) * cell;
                float hp = 0.7f + 0.3f * unit(gi, gj, seed + 13);
                float ph = unit(gi, gj, seed + 15) * 6.28f;
                float rp = reach * (0.8f + 0.4f * unit(gi, gj, seed + 17));
                float dx = x - cx, dz = z - cz;
                float d = (float) Math.sqrt((double) (dx * dx + dz * dz)) + 1.0e-3f;
                if (d >= rp * 1.05f) continue;
                float th = (float) Math.atan2((double) dz, (double) dx);
                float thw = th + 0.20f * (float) Math.sin((double) (d / 107.0f + ph)) + 0.10f * (float) Math.sin((double) (d / 40.0f + 2.0f * ph));
                float sp = 0.5f + 0.5f * (float) Math.cos((double) (spineK * thw + ph));
                float sp2 = 0.5f + 0.5f * (float) Math.cos((double) (2.3f * spineK * thw + 3.0f * ph));
                float ridge = 0.62f * sp + 0.38f * sp2;
                float rr = (float) Math.pow((double) ridge, 0.85);
                rr = rr * (1.0f - SPINE_FLAT) + smooth(0.30f, 0.75f, ridge) * SPINE_FLAT;
                float rch = rp * (0.50f + 0.50f * rr);
                float prof = Math.max(0.0f, Math.min(1.0f, 1.0f - d / rch));
                float base = hp * (float) Math.pow((double) prof, (double) power);
                float val = base;
                float crest = 1.0f;
                if (gullies && prof > 0.0f) {
                    float gsum = 0.0f, wsum = 0.0f;
                    for (int j = 0; j < 4; j++) {
                        float nn = 8.0f * (1 << j);
                        float center = 56.0f * (1 << j);
                        float lg = (float) Math.log((double) (d / center));
                        float wj = (float) Math.exp((double) (-(lg * lg) / 1.1f));
                        float phase = nn * thw + 0.9f * gw1 + 0.5f * gw2 + ph * (j + 1);
                        float u = phase / 6.2831853f;
                        float s = 1.0f - 2.0f * Math.abs(u - (float) Math.floor((double) (u + 0.5f))) * 2.0f;
                        s = Math.max(-1.0f, Math.min(1.0f, s));
                        float g = smooth(CREST0, CREST1, 0.5f + 0.5f * s);
                        gsum += wj * g;
                        wsum += wj;
                    }
                    float g = gsum / (wsum + 1.0e-3f);
                    float amask = smooth(CALM0, CALM1, prof) * (1.0f - 0.75f * smooth(0.78f, 1.0f, prof));
                    float depth = gullyDepth * amask * Math.min(1.0f, wsum) * (float) Math.sqrt((double) base);
                    val = base - depth * (1.0f - g);
                    crest = g;
                }
                if (val > best) {
                    best = val;
                    bestCrest = crest;
                }
            }
        }
        out[0] = best;
        out[1] = bestCrest;
    }

    /** The shape before weathering, 0..1 (out[1] = crest weight); variant 0 = Emerald massifs, 1 = Ruby Ranges. */
    private static float core(NoiseGenerator n, float x, float z, int variant, float[] out) {
        float[] a = new float[2];
        float[] b = new float[2];
        if (variant == 0) {
            massifs(n, x, z, CELL, REACH, PEAK_POWER, PRESENT, SPINE_K, true, GULLY_DEPTH, 1021, a);
            massifs(n, x, z, CELL2, REACH2, POWER2, PRESENT2, SPINE_K2, false, GULLY_DEPTH, 2077, b);
        } else {
            massifs(n, x, z, R_CELL, R_REACH, R_PEAK_POWER, R_PRESENT, R_SPINE_K, true, R_GULLY_DEPTH, 3041, a);
            massifs(n, x, z, R_CELL2, R_REACH2, R_POWER2, R_PRESENT2, R_SPINE_K2, false, R_GULLY_DEPTH, 4093, b);
        }
        float rel = a[0] + 0.20f * b[0] * smooth(0.12f, 0.45f, a[0]) * (1.0f - 0.5f * smooth(0.7f, 1.0f, a[0]));
        out[0] = rel;
        out[1] = a[1];
        return rel;
    }

    /** The Alpine massif shape (0..1) at the warped position (x, z); replaces the old Emerald ridge shape. */
    static float shape(NoiseGenerator n, float x, float z) {
        return shape(n, x, z, 0);
    }

    /** The massif shape of a variant: 0 = Emerald Mountains, 1 = Ruby Ranges. */
    static float shape(NoiseGenerator n, float x, float z, int variant) {
        final float weather = variant == 0 ? WEATHER : R_WEATHER;
        float[] c = new float[2];
        float rel = core(n, x, z, variant, c);
        if (rel <= 0.0f) return 0.0f;
        // steepness of the unweathered shape (blocks per block), from two neighbours 3 warped units (4.8 blocks) away
        float[] t = new float[2];
        float ex = core(n, x + 3.0f, z, variant, t);
        float ez = core(n, x, z + 3.0f, variant, t);
        float gx = (ex - rel) * NOMINAL / 4.8f;
        float gz = (ez - rel) * NOMINAL / 4.8f;
        float slope = (float) Math.sqrt((double) (gx * gx + gz * gz));
        float steep = smooth(0.5f, 1.0f, slope);
        float hb = rel * NOMINAL;
        // broken strata ledges on steep, high rock
        float ledgeMask = steep * smooth(LEDGE_ALT0, LEDGE_ALT1, rel);
        if (ledgeMask > 0.0f) {
            float tt = 8.0f * n.noise2(x / 37.0f + 101.0f, z / 37.0f - 17.0f) * 2.2f + 3.5f * n.noise2(x / 11.0f - 43.0f, z / 11.0f + 61.0f) * 2.2f
                    + 1.8f * n.noise2(x / 4.0f + 9.0f, z / 4.0f - 77.0f) * 2.2f + 6.0f * n.noise2(x / 300.0f + 5.0f, z / 300.0f + 8.0f) * 2.2f;
            float ledge = 5.0f + 4.0f * smooth(-1.0f, 1.0f, n.noise2(x / 88.0f - 33.0f, z / 88.0f + 12.0f) * 2.2f);
            float u = (hb + tt) / ledge;
            float fl = (float) Math.floor((double) u);
            float fr = u - fl;
            float f = (fl + 0.15f * fr + 0.85f * smooth(0.62f, 0.95f, fr)) * ledge;
            hb += (f - tt - hb) * ledgeMask * Math.min(1.0f, 0.95f * weather * 2.5f);
        }
        // loose rubble on the flat ridge tops and steep ground
        float rubbleMask = Math.max(steep, c[1]) * smooth(RUBBLE_ALT0, RUBBLE_ALT1, rel);
        if (rubbleMask > 0.0f) {
            float r = n.noise2(x / 4.4f + 3.0f, z / 4.4f - 9.0f) * 2.2f + 0.7f * n.noise2(x / 1.9f - 6.0f, z / 1.9f + 14.0f) * 2.2f;
            hb += rubbleMask * weather * (float) Math.floor((double) (r * 0.9f + 0.5f)) * 1.0f;
        }
        // Ruby Ranges: sharp spires and crest teeth on the high ground (ridged noise, a sharp crest line every ~100 blocks and a finer one on it)
        if (variant == 1) {
            float spireMask = smooth(0.22f, 0.65f, rel);
            if (spireMask > 0.0f) {
                float s1 = ridged(n, x / 62.0f + 31.0f, z / 62.0f - 17.0f);
                float s2 = ridged(n, x / 26.0f - 9.0f, z / 26.0f + 44.0f);
                hb = hb * (1.0f - 0.12f * spireMask) + spireMask * (s1 * s1 * s1 * 95.0f + s2 * s2 * 30.0f);
            }
        }
        return Math.max(0.0f, hb / NOMINAL);
    }

    private static float ridged(NoiseGenerator n, float x, float z) {
        float v = n.noise2(x, z);
        return 1.0f - (float) Math.sqrt(v * v + 0.0144f) + 0.04f;
    }
}
