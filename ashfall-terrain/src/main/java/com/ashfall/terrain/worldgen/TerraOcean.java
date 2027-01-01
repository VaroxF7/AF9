package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The sea floors of the oceans, built the way block games build theirs (docs/ashfall_terrain-oceans.md): calm plains whose one-block steps run like contour lines, a
 * shallow shelf that ends in a sudden cliff in one place and in a long ramp in the next, and a few big, clear forms with nothing between them.
 *
 * <p>All oceans share one skeleton of three levels ({@link #depth}): the shelf, 12 to 20 blocks deep, along the coasts and on banks far out; the open plain, 34
 * to 52 deep; and wide basins of 56 to 84. On it every ocean has its own forms. Warm: mounds of reef rock and flat-topped pillars on white sand, now and then a
 * blue hole. Lukewarm: wide sand terraces and low sand bars. Ocean: rounded gravel mounds and flat-floored ravines. Cold: cliffs in storeys, groups of rock
 * pillars, canyons. Breakaway: low moraines and a single step of cliff. Arctic Serene: wide bare ground with long rounded rock backs.
 *
 * <p>The oceans follow the climate temperature, and every floor is a pure function of the terrain noise, the position, the distance from the coast and
 * that temperature. Where two oceans meet, both floors are computed and mixed by a weight that runs smoothly over {@link #BLEND} on either side of the
 * limit, a few hundred blocks, so one landscape turns into the next without a line. Real chunks, the biome layer, SeedGen and the GPU kernel
 * ({@code ocean.cl}, written from this file by {@code tools/ocean_cl.py}) all use these functions: change this file, then run the script.
 */
public final class TerraOcean {
    private TerraOcean() {}

    /** The climate temperatures where one ocean ends and the next begins. */
    public static final float WARM_FROM = 0.30f, LUKEWARM_FROM = 0.10f, OCEAN_FROM = -0.10f, COLD_FROM = -0.36f, BREAKAWAY_FROM = -0.48f;
    /** Half the width of the band (in climate temperature) over which two neighbouring sea floors are mixed. */
    static final float BLEND = 0.045f;

    /** How deep (blocks under the sea level) the shelf, the open plain and the basins of each ocean lie, warm to arctic. */
    static final float[] SHELF = {12.0f, 13.0f, 15.0f, 18.0f, 18.0f, 20.0f};
    static final float[] DEEP = {34.0f, 38.0f, 44.0f, 52.0f, 48.0f, 50.0f};
    static final float[] BASIN = {56.0f, 72.0f, 77.0f, 84.0f, 76.0f, 78.0f};

    private static float smooth(float a, float b, float x) {
        return TerraTerrain.smooth(a, b, x);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // kernel: from here on ocean.cl is a translation of this file

    /** 0 where the drops between the levels are cliffs, 1 where they are long ramps. */
    static float softness(NoiseGenerator n, int wx, int wz) {
        return smooth(-0.12f, 0.30f, n.noise2(wx / 370.0f + 77.0f, wz / 370.0f - 219.0f));
    }

    /** Two storeys with a ledge half way: 0 to 1 over a drop that runs from 0 to 1. */
    static float storeys(float t) {
        return 0.5f * smooth(0.0f, 0.40f, t) + 0.5f * smooth(0.56f, 1.0f, t);
    }

    /** The width of the coastal shelf. */
    static float shelfEdge(NoiseGenerator n, int wx, int wz) {
        return 86.0f + n.noise2(wx / 480.0f - 133.0f, wz / 480.0f + 61.0f) * 42.0f + n.noise2(wx / 140.0f + 31.0f, wz / 140.0f + 47.0f) * 18.0f;
    }

    /** How far a column has left the shelf for the plain, 0 to 1. The shelf is 20 to 150 blocks wide; banks as high as the shelf lie far out too. */
    static float descent(NoiseGenerator n, int wx, int wz, float dn, float soft, float bank) {
        float rough = n.noise2(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 3.5f * (1.0f - soft);
        float edge = shelfEdge(n, wx, wz) + rough;
        return storeys(smooth(edge, edge + lerp(10.0f, 125.0f, soft), dn)) * (1.0f - 0.92f * storeys(smooth(0.34f, 0.34f + lerp(0.050f, 0.36f, soft), bank + rough * 0.004f)));
    }

    /** Where it comes near to 1 there is a bank, as high as the shelf. */
    static float bank(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 430.0f + 203.0f, wz / 430.0f - 77.0f) * 0.82f + n.noise2(wx / 110.0f - 9.0f, wz / 110.0f + 51.0f) * 0.18f;
    }

    /** How far a column lies down in a basin, 0 to 1: wide flat floors behind a drop of their own, never close to a shelf or a bank. */
    static float basin(NoiseGenerator n, int wx, int wz, float dn, float soft, float bank) {
        float c = n.noise2(wx / 520.0f + 33.0f, wz / 520.0f - 271.0f) * 0.86f + n.noise2(wx / 120.0f - 77.0f, wz / 120.0f + 23.0f) * 0.14f;
        c += n.noise2(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 0.014f * (1.0f - soft);
        float g = storeys(smooth(0.20f, 0.20f + lerp(0.050f, 0.24f, soft), c));
        return g * smooth(190.0f, 330.0f, dn) * (1.0f - smooth(-0.05f, 0.24f, bank));
    }

    /**
     * The depth of the sea floor in blocks under the sea level (positive down).
     *
     * @param dn   the distance from the shore in blocks with its slow warp (never negative)
     * @param temp the climate temperature
     */
    static float depth(NoiseGenerator n, int wx, int wz, float dn, float temp) {
        float soft = softness(n, wx, wz);
        float bank = bank(n, wx, wz);
        float f = descent(n, wx, wz, dn, soft, bank);
        float g = basin(n, wx, wz, dn, soft, bank);
        float off = smooth(24.0f, 90.0f, dn); // landscapes start past the beach's own shallows
        if (temp > WARM_FROM + BLEND) return warm(n, wx, wz, dn, soft, f, g, off);
        if (temp > WARM_FROM - BLEND) return lerp(lukewarm(n, wx, wz, dn, soft, f, g, off), warm(n, wx, wz, dn, soft, f, g, off), smooth(WARM_FROM - BLEND, WARM_FROM + BLEND, temp));
        if (temp > LUKEWARM_FROM + BLEND) return lukewarm(n, wx, wz, dn, soft, f, g, off);
        if (temp > LUKEWARM_FROM - BLEND) return lerp(kelp(n, wx, wz, dn, soft, f, g, off), lukewarm(n, wx, wz, dn, soft, f, g, off), smooth(LUKEWARM_FROM - BLEND, LUKEWARM_FROM + BLEND, temp));
        if (temp > OCEAN_FROM + BLEND) return kelp(n, wx, wz, dn, soft, f, g, off);
        if (temp > OCEAN_FROM - BLEND) return lerp(crags(n, wx, wz, dn, soft, f, g, off), kelp(n, wx, wz, dn, soft, f, g, off), smooth(OCEAN_FROM - BLEND, OCEAN_FROM + BLEND, temp));
        if (temp > COLD_FROM + BLEND) return crags(n, wx, wz, dn, soft, f, g, off);
        if (temp > COLD_FROM - BLEND) return lerp(breakaway(n, wx, wz, dn, soft, f, g, off), crags(n, wx, wz, dn, soft, f, g, off), smooth(COLD_FROM - BLEND, COLD_FROM + BLEND, temp));
        if (temp > BREAKAWAY_FROM + BLEND) return breakaway(n, wx, wz, dn, soft, f, g, off);
        if (temp > BREAKAWAY_FROM - BLEND) return lerp(arctic(n, wx, wz, dn, soft, f, g, off), breakaway(n, wx, wz, dn, soft, f, g, off), smooth(BREAKAWAY_FROM - BLEND, BREAKAWAY_FROM + BLEND, temp));
        return arctic(n, wx, wz, dn, soft, f, g, off);
    }

    /** The bare ground of one ocean, shelf, plain or basin, without its landscape. */
    private static float level(int ocean, float f, float g) {
        return lerp(lerp(SHELF[ocean], DEEP[ocean], f), BASIN[ocean], g * f);
    }

    /** Ground that stands {@code high} blocks over the floor, but comes no closer than {@code top} blocks to the surface. */
    private static float raise(float depth, float high, float top) {
        return high <= 0.0f ? depth : Math.max(Math.min(depth, top), depth - high);
    }

    /**
     * Rock pillars, at most one in each cell of a jittered grid: how many blocks one stands above the floor at a column (0 where none). A terraced foot, a steep
     * wall, a ledge, a second wall, and a flat top on which nothing is quite level. {@code share} of the cells hold one, its radius is {@code r0} to
     * {@code r0 + r1} blocks (which must stay under a fifth of a cell, so the four cells around a column are enough).
     */
    static float pillar(NoiseGenerator n, int wx, int wz, float cell, float share, float r0, float r1, float h0, float h1, float salt) {
        float px = wx + n.noise2(wx / 15.0f + salt, wz / 15.0f - 7.0f) * 3.0f;
        float pz = wz + n.noise2(wx / 15.0f - 53.0f, wz / 15.0f + salt) * 3.0f;
        int ci = (int) Math.floor(px / cell - 0.5f);
        int cj = (int) Math.floor(pz / cell - 0.5f);
        float best = 0.0f;
        for (int j = cj; j <= cj + 1; j++) {
            for (int i = ci; i <= ci + 1; i++) {
                float u = n.noise2(i * 31.7f + salt, j * 47.9f - 113.3f) * 0.5f + 0.5f;
                if (u > share + 0.12f) continue; // the noise gathers around the middle; the share is a rough one
                float jx = n.noise2(i * 53.3f - 17.1f + salt, j * 29.9f + 71.7f) * 0.25f;
                float jz = n.noise2(i * 41.9f + 97.3f, j * 61.1f - 23.9f + salt) * 0.25f;
                float v = n.noise2(i * 23.3f + 211.9f + salt, j * 37.1f + 5.3f) * 0.5f + 0.5f;
                float dx = px - (i + 0.5f + jx) * cell;
                float dz = pz - (j + 0.5f + jz) * cell;
                float r = r0 + r1 * v;
                float t = 1.0f - (float) Math.sqrt(dx * dx + dz * dz) / r;
                if (t <= 0.0f) continue;
                float ledge = 0.40f + 0.8f * jx; // how high up the ledge runs differs from pillar to pillar
                float h = 0.20f * smooth(0.0f, 0.34f, t) + ledge * smooth(0.30f, 0.44f, t) + (0.80f - ledge) * smooth(0.50f, 0.64f, t);
                h *= h0 + h1 * (2.0f * u);
                if (h > best) best = h;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ Warm Ocean: reefs on white sand

    /**
     * How much reef rock stands at a column of a warm sea, 0 to 1: broad ragged mounds in groups, with sand between them. The corals grow on it
     * ({@link TerraReef}) and nowhere else.
     */
    static float reefRock(NoiseGenerator n, int ocean, int wx, int wz) {
        float rare = ocean == 0 ? 1.0f : smooth(0.18f, 0.42f, n.noise2(wx / 330.0f - 61.0f, wz / 330.0f + 37.0f)); // the lukewarm seas have few
        if (rare <= 0.0f) return 0.0f;
        float group = smooth(-0.26f, 0.06f, n.noise2(wx / 190.0f + 211.0f, wz / 190.0f - 211.0f));
        float r = n.noise2(wx / 47.0f + 3.0f, wz / 47.0f + 57.0f) * 0.76f + n.noise2(wx / 18.0f - 19.0f, wz / 18.0f + 11.0f) * 0.24f;
        return rare * group * smooth(-0.08f, 0.52f, r);
    }

    /** Clean sand in wide steps, with mounds of reef rock 4 to 9 blocks high standing in groups on it, lone pillars, and here and there a blue hole in the shelf. */
    static float warm(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float depth = level(0, f, g) + (n.noise2(wx / 115.0f + 21.0f, wz / 115.0f - 7.0f) * 2.4f + n.noise2(wx / 40.0f - 5.0f, wz / 40.0f + 29.0f) * 0.7f) * off;
        float mound = reefRock(n, 0, wx, wz) * (6.5f + 3.0f * n.noise2(wx / 90.0f + 13.0f, wz / 90.0f - 55.0f));
        depth = raise(depth, mound * off, 8.0f);
        if (f > 0.5f) {
            float lone = pillar(n, wx, wz, 118.0f, 0.36f, 11.0f, 8.0f, 13.0f, 9.0f, 700.0f);
            depth = raise(depth, lone * smooth(0.5f, 0.9f, f), 10.0f);
        }
        if (f < 0.35f && dn > 40.0f) {
            float hole = pillar(n, wx, wz, 520.0f, 0.30f, 16.0f, 12.0f, 1.0f, 0.0f, -900.0f);
            depth = lerp(depth, Math.max(depth, 47.0f), hole * smooth(40.0f, 75.0f, dn) * (1.0f - smooth(0.10f, 0.30f, f)));
        }
        return depth;
    }

    // ------------------------------------------------------------------ Lukewarm Ocean: sand terraces

    /** Wide swells of sand whose steps follow each other like contour lines on a map, low sand bars, and a rare outcrop of rock. */
    static float lukewarm(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float x = wx + n.noise2(wx / 90.0f + 15.0f, wz / 90.0f - 83.0f) * 18.0f;
        float z = wz + n.noise2(wx / 90.0f - 67.0f, wz / 90.0f + 37.0f) * 18.0f;
        float swell = n.noise2(wx / 160.0f + 171.0f, wz / 160.0f - 9.0f) * lerp(2.5f, 6.0f, f) + n.noise2(wx / 50.0f - 3.0f, wz / 50.0f + 141.0f) * 0.9f;
        float depth = level(1, f, g) + swell * off;
        float bar = smooth(0.74f, 1.0f, 1.0f - Math.abs(n.noise2((x * 0.8f + z * 0.6f) / 175.0f + 33.0f, (z * 0.8f - x * 0.6f) / 62.0f - 57.0f)));
        depth = raise(depth, bar * 3.6f * smooth(-0.05f, 0.25f, n.noise2(wx / 210.0f - 41.0f, wz / 210.0f + 111.0f)) * off, 7.0f);
        float rock = reefRock(n, 1, wx, wz);
        return raise(depth, rock * 5.5f * off, 9.0f);
    }

    // ------------------------------------------------------------------ Ocean: gravel plains and kelp

    /** The plain everyone knows: gravel in low steps, a rounded mound or two in every view, and now and then a ravine with a flat floor. */
    static float kelp(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float depth = level(2, f, g) + (n.noise2(wx / 135.0f - 101.0f, wz / 135.0f + 43.0f) * 3.6f + n.noise2(wx / 45.0f + 7.0f, wz / 45.0f - 129.0f) * 1.0f) * off;
        float mound = smooth(0.14f, 0.74f, n.noise2(wx / 76.0f + 5.0f, wz / 76.0f + 311.0f) * 0.84f + n.noise2(wx / 25.0f - 59.0f, wz / 25.0f - 17.0f) * 0.16f);
        depth = raise(depth, mound * 9.0f * off, 9.0f);
        if (f > 0.5f) {
            float lone = pillar(n, wx, wz, 150.0f, 0.24f, 11.0f, 9.0f, 11.0f, 9.0f, 300.0f);
            depth = raise(depth, lone * smooth(0.5f, 0.9f, f), 12.0f);
        }
        float line = Math.abs(n.noise2(wx / 340.0f - 401.0f, wz / 340.0f + 19.0f) + n.noise2(wx / 70.0f + 13.0f, wz / 70.0f - 37.0f) * 0.08f + n.noise2(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 0.006f);
        float open = smooth(0.0f, 0.2f, n.noise2(wx / 430.0f + 61.0f, wz / 430.0f + 131.0f)) * smooth(0.6f, 1.0f, f) * (1.0f - g);
        return depth + storeys(1.0f - smooth(0.040f, 0.075f, line)) * open * 19.0f;
    }

    // ------------------------------------------------------------------ Cold Ocean: cliffs

    /** The rugged one: the plain climbs in two storeys behind cliffs, rock pillars stand in groups, and canyons with flat floors run through it. */
    static float crags(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float depth = level(3, f, g) + (n.noise2(wx / 120.0f + 91.0f, wz / 120.0f + 27.0f) * 3.8f + n.noise2(wx / 42.0f - 13.0f, wz / 42.0f - 117.0f) * 1.2f) * off;
        float q = n.noise2(wx / 215.0f + 19.0f, wz / 215.0f - 63.0f) * 0.80f + n.noise2(wx / 66.0f - 45.0f, wz / 66.0f + 9.0f) * 0.20f + n.noise2(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.035f;
        float wall = lerp(0.055f, 0.16f, soft);
        float country = (smooth(0.02f, 0.02f + wall, q) * 13.0f + smooth(0.32f, 0.32f + wall, q) * 11.0f) * lerp(0.25f, 1.0f, f) * (1.0f - g);
        depth = raise(depth, country * off, 13.0f);
        float grove = smooth(-0.12f, 0.08f, n.noise2(wx / 330.0f - 211.0f, wz / 330.0f + 157.0f));
        if (grove > 0.0f && f > 0.5f) {
            float stack = pillar(n, wx, wz, 86.0f, 0.50f, 8.0f, 8.0f, 13.0f, 13.0f, 1100.0f);
            depth = raise(depth, stack * grove * smooth(0.5f, 0.9f, f), 12.0f);
        }
        float line = Math.abs(n.noise2(wx / 700.0f + 33.0f, wz / 700.0f - 271.0f) + n.noise2(wx / 130.0f - 77.0f, wz / 130.0f + 23.0f) * 0.05f + n.noise2(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.004f);
        float cut = storeys(1.0f - smooth(0.045f, 0.075f, line)) * smooth(0.8f, 1.0f, f) * smooth(-0.1f, 0.1f, n.noise2(wx / 520.0f + 61.0f, wz / 520.0f + 131.0f));
        return lerp(depth, Math.max(depth, 88.0f + n.noise2(wx / 60.0f + 29.0f, wz / 60.0f - 11.0f) * 1.6f), cut);
    }

    // ------------------------------------------------------------------ Breakaway Ocean: where the ice breaks up

    /** Between the cold cliffs and the calm of the Arctic: low rounded moraines on open gravel and a single storey of cliff. */
    static float breakaway(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float depth = level(4, f, g) + (n.noise2(wx / 150.0f - 21.0f, wz / 150.0f + 303.0f) * 4.0f + n.noise2(wx / 48.0f + 3.0f, wz / 48.0f + 45.0f) * 1.0f) * off;
        float q = n.noise2(wx / 240.0f + 71.0f, wz / 240.0f + 87.0f) * 0.84f + n.noise2(wx / 70.0f - 7.0f, wz / 70.0f - 191.0f) * 0.16f + n.noise2(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.035f;
        float step = smooth(0.24f, 0.24f + lerp(0.055f, 0.22f, soft), q) * 12.0f * f * (1.0f - g);
        float bow = Math.abs(n.noise2(wx / 200.0f + 501.0f, wz / 200.0f - 33.0f) + n.noise2(wx / 62.0f + 3.0f, wz / 62.0f + 45.0f) * 0.07f);
        float moraine = (1.0f - smooth(0.0f, 0.24f, bow)) * smooth(0.0f, 0.35f, n.noise2(wx / 260.0f - 7.0f, wz / 260.0f - 191.0f));
        return raise(depth, (step + moraine * 5.5f) * off, 13.0f);
    }

    // ------------------------------------------------------------------ Arctic Serene: bare and wide

    /** Hardly a step in sight: wide swells of bare gravel, with long rounded rock backs that the ice polished. */
    static float arctic(NoiseGenerator n, int wx, int wz, float dn, float soft, float f, float g, float off) {
        float depth = level(5, f, g) + (n.noise2(wx / 260.0f + 65.0f, wz / 260.0f - 149.0f) * 5.0f + n.noise2(wx / 72.0f + 23.0f, wz / 72.0f + 67.0f) * 1.2f) * off;
        float a = wx * 0.602f + wz * 0.799f, b = wz * 0.602f - wx * 0.799f;
        float back = smooth(0.18f, 0.80f, n.noise2(a / 125.0f + 11.0f, b / 58.0f - 27.0f));
        return raise(depth, back * 9.0f * off, 14.0f);
    }
}
