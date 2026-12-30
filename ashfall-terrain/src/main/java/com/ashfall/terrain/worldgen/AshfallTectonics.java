package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Terrain shaping the way Minecraft 1.18+ (Caves and Cliffs) builds its land, written from scratch for the heightfield: a "weirdness" noise folded
 * into peaks and valleys, and a smooth spline that turns the fold into height. The fold puts crest lines where the noise crosses 2/3 and valley
 * floors where it crosses 0, so crests and valleys are long, connected lines (drainage and ridge networks) and not blobs; on top of the
 * crests sits a jaggedness noise that makes summits rough, while the valleys stay smooth.
 *
 * <p>Two users: {@link AshfallMountains#mountainElevation} (the tall ranges, whose placement and rarity are still the mountain mask) and
 * {@link AshfallTerrain#computeHeight} (hill country: the folded rolling land between the plains and the ranges). Both are pure functions of
 * (noise, x, z), so SeedGen LODs and real chunks agree.
 */
final class AshfallTectonics {

    private AshfallTectonics() {}

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float x) {
        return Math.max(0.0f, Math.min(1.0f, x));
    }

    /**
     * Monotone cubic (Fritsch-Carlson) through the control points, so a spline of heights never overshoots and has no flat steps at the knots.
     * xs strictly increasing; x outside the range takes the end values.
     */
    static float spline(float x, float[] xs, float[] ys) {
        int n = xs.length;
        if (x <= xs[0]) return ys[0];
        if (x >= xs[n - 1]) return ys[n - 1];
        int i = 0;
        while (x > xs[i + 1]) i++;
        float m0 = tangent(xs, ys, i);
        float m1 = tangent(xs, ys, i + 1);
        float h = xs[i + 1] - xs[i];
        float t = (x - xs[i]) / h;
        float t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m0 + (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m1;
    }

    private static float tangent(float[] xs, float[] ys, int k) {
        int n = xs.length;
        if (k == 0) return (ys[1] - ys[0]) / (xs[1] - xs[0]);
        if (k == n - 1) return (ys[n - 1] - ys[n - 2]) / (xs[n - 1] - xs[n - 2]);
        float a = (ys[k] - ys[k - 1]) / (xs[k] - xs[k - 1]);
        float b = (ys[k + 1] - ys[k]) / (xs[k + 1] - xs[k]);
        if (a * b <= 0.0f) return 0.0f;
        return 2.0f * a * b / (a + b); // harmonic mean keeps the curve monotone
    }

    /** Weirdness-like noise in about -1..1 (stretched to reach the folding thresholds), domain-warped so the crest lines wander. */
    static float weirdness(NoiseGenerator n, float x, float z, float scale, float seedX, float seedZ) {
        float wx = x + n.noise2(x / 310.0f + seedX, z / 310.0f - seedZ) * 70.0f;
        float wz = z + n.noise2(x / 310.0f - seedZ, z / 310.0f + seedX) * 70.0f;
        float w = n.noise2(wx / scale + seedX * 0.37f, wz / scale + seedZ * 0.21f) * 0.78f
                + n.noise2(wx / (scale * 0.43f) - seedZ * 0.11f, wz / (scale * 0.43f) + seedX * 0.17f) * 0.22f;
        return Math.max(-1.0f, Math.min(1.0f, w * 1.45f));
    }

    /** The vanilla fold: -1 at the valley floors, +1 on the crest lines, 0 on the slopes between and at the extremes of the noise. */
    static float peaksValleys(float w) {
        return -3.0f * (Math.abs(Math.abs(w) - 2.0f / 3.0f) - 1.0f / 3.0f);
    }

    private static final float[] PV_X = {-1.0f, -0.78f, -0.35f, 0.0f, 0.38f, 0.74f, 1.0f};
    /** Height 0..1 against the fold: a broad low valley floor, a long steady climb on the flanks, a rounded crown at the crests. */
    private static final float[] PV_Y = {0.00f, 0.05f, 0.22f, 0.42f, 0.68f, 0.92f, 1.00f};

    /** Mountain style (default 1): 0 = rounded folded ridges, 1 = Tectonic-like (long aligned ranges, broad shoulders), 2 = Terralith-like (cliff bands, jagged crowns). */
    static int style = 1;

    /** Length scale of the mountain massifs of the style (1 = the original size of about 500 blocks across). */
    static float massifScale() {
        return (style == 1 ? 2.2f : style == 2 ? 1.6f : 1.0f) * WIDEN;
    }

    /** How much wider the ranges are than the original: the mask and the shape inside it are stretched by this in both directions (the heights are not). */
    static final float WIDEN = 1.6f;

    /** Range height scale of the style (the caller multiplies the range height by it). */
    static float rangeScale() {
        return style == 1 ? 1.18f : style == 2 ? 1.10f : 1.0f;
    }

    private static final float STYLE1_COS = (float) Math.cos(0.62), STYLE1_SIN = (float) Math.sin(0.62);

    /** Tectonic-like ranges run along one direction (like a mountain belt): the fold's coordinates are rotated and stretched about 1.8 times along it. */
    private static float alignU(float fx, float fz) {
        return (fx * STYLE1_COS + fz * STYLE1_SIN) * 0.55f;
    }

    private static float alignV(float fx, float fz) {
        return -fx * STYLE1_SIN + fz * STYLE1_COS;
    }

    private static final float[] PV_Y_TECTONIC = {0.00f, 0.04f, 0.15f, 0.34f, 0.64f, 0.90f, 1.00f};

    /**
     * 0..1 mountain shape for a range of full strength (the caller scales it by the mountain mask and the range height): spline of the folded
     * weirdness, plus rough jaggedness on the high parts. The valleys between the crests are wide, low and smooth.
     */
    static float mountainShape(NoiseGenerator n, float fx, float fz, float mountains) {
        float gx = fx, gz = fz;
        if (style == 1) {
            gx = alignU(fx, fz);
            gz = alignV(fx, fz);
        }
        float s1 = style == 1 ? 190.0f : style == 2 ? 170.0f : 150.0f;
        float s2 = style == 1 ? 330.0f : style == 2 ? 300.0f : 270.0f;
        float pv = peaksValleys(weirdness(n, gx, gz, s1, 13.0f, 29.0f));
        float base = spline(pv, PV_X, style == 1 ? PV_Y_TECTONIC : PV_Y);
        // crests are higher where a second, slower fold agrees: some crests rise to real summits, others stay shoulder ridges
        float pv2 = peaksValleys(weirdness(n, gx, gz, s2, 71.0f, 5.0f));
        float summit = smooth(0.25f, 0.95f, pv2) * smooth(0.45f, 1.0f, base);
        float height = clamp01(base * (0.86f + 0.14f * summit) + (style == 0 ? 0.10f : 0.16f) * summit * summit);
        if (style == 2) {
            // Terralith-like: the climb comes in cliff bands (steep faces between broad ledges), with the crowns left high and jagged
            float bands = 6.0f;
            float t = height * bands;
            float fl = (float) Math.floor(t);
            float face = fl + smooth(0.50f, 0.80f, t - fl);
            float stepped = clamp01(face / bands);
            height = lerp(height, stepped, 0.62f * smooth(0.12f, 0.45f, height));
        }
        // jaggedness: rough rock on the high ground only (vanilla scales it by the crest height as well)
        float jag = n.noise2(fx / 21.0f + 211.0f, fz / 21.0f - 97.0f) * 0.55f + n.noise2(fx / 9.0f - 33.0f, fz / 9.0f + 140.0f) * 0.25f
                + n.noise2(fx / 47.0f + 8.0f, fz / 47.0f + 61.0f) * 0.20f;
        float jagAmp = style == 2 ? 0.115f : style == 1 ? 0.075f : 0.05f;
        float amp = jagAmp * smooth(0.40f, 0.95f, height) * smooth(0.35f, 0.9f, mountains);
        return clamp01(height + jag * amp);
    }

    /**
     * 0..1: how much a column sits on a crest line of the ranges' fold (1 on and near the crests, 0 in the valleys). The range envelope is pulled
     * in along the valleys with it, so the outer slopes of a massif run out along spurs and notch in at gullies instead of following the
     * smooth outline of the mountain mask.
     */
    static float crestAgreement(NoiseGenerator n, float fx, float fz) {
        float gx = fx, gz = fz;
        if (style == 1) {
            gx = alignU(fx, fz);
            gz = alignV(fx, fz);
        }
        float s1 = style == 1 ? 190.0f : style == 2 ? 170.0f : 150.0f;
        return smooth(-0.55f, 0.70f, peaksValleys(weirdness(n, gx, gz, s1, 13.0f, 29.0f)));
    }

    private static final float[] HILL_X = {-1.0f, -0.6f, -0.1f, 0.35f, 0.8f, 1.0f};
    private static final float[] HILL_Y = {0.00f, 0.10f, 0.34f, 0.66f, 0.92f, 1.00f};

    /**
     * Hill country relief in blocks (before the biome layer's flatness and the coast fade): rolling hills and low ridgelines between the plains
     * and the big ranges. Regions of a thousand blocks are open plain, gentle swell or real hill country; inside hill country the folded
     * noise gives connected ridge and valley lines 15 to 45 blocks tall, with a touch of roughness on the crests.
     */
    static float hillRelief(NoiseGenerator n, int wx, int wz) {
        float region = n.noise2(wx / 1100.0f + 57.0f, wz / 1100.0f - 123.0f) * 0.5f + 0.5f;
        float weight = smooth(0.22f, 0.50f, region);
        if (weight <= 0.0f) return 0.0f;
        float fx = wx + n.noise2(wx / 240.0f + 5.0f, wz / 240.0f - 61.0f) * 55.0f;
        float fz = wz + n.noise2(wx / 240.0f - 91.0f, wz / 240.0f + 13.0f) * 55.0f;
        float pv = peaksValleys(weirdness(n, fx, fz, 460.0f, 41.0f, 17.0f));
        float shape = spline(pv, HILL_X, HILL_Y);
        float amp = 28.0f + 46.0f * smooth(0.40f, 0.90f, n.noise2(wx / 760.0f - 211.0f, wz / 760.0f + 311.0f) * 0.5f + 0.5f);
        float rough = (n.noise2(fx / 23.0f + 71.0f, fz / 23.0f - 5.0f) * 0.6f + n.noise2(fx / 10.0f - 19.0f, fz / 10.0f + 83.0f) * 0.25f) * 1.6f * shape;
        // second, tighter fold: side ridges and gullies on the hill flanks, strongest on the middle slopes
        float pv2 = peaksValleys(weirdness(n, fx, fz, 170.0f, 97.0f, 61.0f));
        float flank = spline(pv2, HILL_X, HILL_Y) * 0.55f * (0.35f + 0.65f * shape) * 8.0f;
        return weight * (shape * amp + flank + rough);
    }
}
