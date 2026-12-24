package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * The sea floors of the oceans. Every ocean has a landscape of its own (Warm: coral platforms, lagoons, pinnacles and blue holes; Lukewarm: stepped
 * plateaus split by sandy channels; Ocean: kelp banks, rolling hills, crags and ravines; Cold: ridges, rock spires and trenches; Breakaway: moraines and
 * iceberg scours; Arctic Serene: smooth glacial troughs between broad banks) and a depth of its own, 62 blocks in the warm seas to 110 in the cold ones
 * and about 140 in a trench.
 *
 * <p>The oceans follow the climate temperature, and every floor is a pure function of the terrain noise, the position, the distance from the coast and
 * that temperature. Where two oceans meet, both floors are computed and mixed by a weight that runs smoothly over {@link #BLEND} on either side of the
 * limit, a few hundred blocks, so one landscape turns into the next without a line. Real chunks, the biome layer, SeedGen and the GPU kernel
 * ({@code ocean.cl}, line for line) all use these functions: change them together.
 */
public final class NovigenOcean {
    private NovigenOcean() {}

    /** The climate temperatures where one ocean ends and the next begins. */
    public static final float WARM_FROM = 0.30f, LUKEWARM_FROM = 0.10f, OCEAN_FROM = -0.10f, COLD_FROM = -0.36f, BREAKAWAY_FROM = -0.48f;
    /** Half the width of the band (in climate temperature) over which two neighbouring sea floors are mixed. */
    static final float BLEND = 0.045f;

    /** How deep (blocks under the sea level) the open floor of each ocean lies, warm to arctic. */
    static final float[] DEEP = {62.0f, 72.0f, 86.0f, 110.0f, 96.0f, 104.0f};
    /** How deep the shelf along the coast lies. */
    static final float[] SHELF = {7.0f, 11.0f, 14.0f, 18.0f, 18.0f, 21.0f};

    private static float smooth(float a, float b, float x) {
        return NovigenTerrain.smooth(a, b, x);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** 0..1: how far a column has left the coastal shelf for the deep: the shelf is 45 to 150 blocks wide, the slope behind it 150 to 210. */
    static float descent(NoiseGenerator n, int wx, int wz, float dn) {
        float shelf = 70.0f + n.noise2(wx / 610.0f + 77.0f, wz / 610.0f - 219.0f) * 42.0f;
        float slope = 175.0f + n.noise2(wx / 480.0f - 133.0f, wz / 480.0f + 61.0f) * 35.0f;
        return NovigenTerrain.smoother(shelf, shelf + slope, dn);
    }

    /**
     * The depth of the sea floor in blocks under the sea level (positive down).
     *
     * @param dn   the distance from the shore in blocks with its slow warp (never negative)
     * @param temp the climate temperature
     */
    static float depth(NoiseGenerator n, int wx, int wz, float dn, float temp) {
        float f = descent(n, wx, wz, dn);
        float off = smooth(24.0f, 90.0f, dn); // landscapes start past the beach's own shallows
        if (temp > WARM_FROM + BLEND) return warm(n, wx, wz, dn, f, off);
        if (temp > WARM_FROM - BLEND) return lerp(lukewarm(n, wx, wz, dn, f, off), warm(n, wx, wz, dn, f, off), smooth(WARM_FROM - BLEND, WARM_FROM + BLEND, temp));
        if (temp > LUKEWARM_FROM + BLEND) return lukewarm(n, wx, wz, dn, f, off);
        if (temp > LUKEWARM_FROM - BLEND) return lerp(kelp(n, wx, wz, dn, f, off), lukewarm(n, wx, wz, dn, f, off), smooth(LUKEWARM_FROM - BLEND, LUKEWARM_FROM + BLEND, temp));
        if (temp > OCEAN_FROM + BLEND) return kelp(n, wx, wz, dn, f, off);
        if (temp > OCEAN_FROM - BLEND) return lerp(crags(n, wx, wz, dn, f, off), kelp(n, wx, wz, dn, f, off), smooth(OCEAN_FROM - BLEND, OCEAN_FROM + BLEND, temp));
        if (temp > COLD_FROM + BLEND) return crags(n, wx, wz, dn, f, off);
        if (temp > COLD_FROM - BLEND) return lerp(breakaway(n, wx, wz, dn, f, off), crags(n, wx, wz, dn, f, off), smooth(COLD_FROM - BLEND, COLD_FROM + BLEND, temp));
        if (temp > BREAKAWAY_FROM + BLEND) return breakaway(n, wx, wz, dn, f, off);
        if (temp > BREAKAWAY_FROM - BLEND) return lerp(arctic(n, wx, wz, dn, f, off), breakaway(n, wx, wz, dn, f, off), smooth(BREAKAWAY_FROM - BLEND, BREAKAWAY_FROM + BLEND, temp));
        return arctic(n, wx, wz, dn, f, off);
    }

    /** The bare slope of one ocean, shelf to deep, without its landscape. */
    private static float base(int ocean, float f) {
        return lerp(SHELF[ocean], DEEP[ocean], f);
    }

    // ------------------------------------------------------------------ Warm Ocean: coral gardens

    /**
     * Flat coral platforms a few blocks under the water with steep sides, split by sand channels and lagoons; their outer edge breaks up into spurs and
     * grooves and falls away as a wall. Off the shelf lone pinnacles with flat tops climb from the white sand of the deep, and here and there a blue
     * hole drops straight through the shelf.
     */
    static float warm(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float depth = base(0, f) + n.noise2(wx / 120.0f + 21.0f, wz / 120.0f - 7.0f) * lerp(1.5f, 5.0f, f);
        // platforms: on the shelf and over the upper half of the slope, fewer further out
        float x = wx + n.noise2(wx / 60.0f - 31.0f, wz / 60.0f + 5.0f) * 16.0f;
        float z = wz + n.noise2(wx / 60.0f + 87.0f, wz / 60.0f - 43.0f) * 16.0f;
        float p = n.noise2(x / 118.0f + 3.0f, z / 118.0f + 57.0f) * 0.75f + n.noise2(x / 41.0f - 19.0f, z / 41.0f + 11.0f) * 0.25f;
        // spurs and grooves: the edge of a platform is cut into fingers
        p += n.noise2(wx / 13.0f + 9.0f, wz / 13.0f - 71.0f) * 0.09f;
        float need = lerp(-0.12f, 0.40f, f);
        float plat = smooth(need, need + 0.15f, p) * off * (1.0f - smooth(0.75f, 0.95f, f));
        float top = 5.5f + 2.5f * (n.noise2(wx / 75.0f - 5.0f, wz / 75.0f + 29.0f) * 0.5f + 0.5f) + 9.0f * f + n.noise2(wx / 9.0f + 77.0f, wz / 9.0f - 3.0f) * 0.9f;
        // the channels between the platforms are scooped a little deeper than the shelf
        depth += 4.5f * off * (1.0f - f) * (1.0f - smooth(-0.35f, 0.0f, p));
        depth = lerp(depth, Math.min(depth, top), plat);
        if (f > 0.25f) {
            float outer = smooth(0.25f, 0.6f, f);
            // patch reefs off the shelf: broad tables, the largest of them rings with a lagoon in the middle (small atolls)
            float t = n.noise2(x / 205.0f - 77.0f, z / 205.0f + 163.0f) * 0.85f + n.noise2(wx / 37.0f + 5.0f, wz / 37.0f + 27.0f) * 0.12f + n.noise2(wx / 13.0f + 9.0f, wz / 13.0f - 71.0f) * 0.05f;
            float table = smooth(0.34f, 0.44f, t) * outer;
            if (table > 0.0f) {
                float rim = 9.0f + 5.0f * (n.noise2(wx / 90.0f + 13.0f, wz / 90.0f - 55.0f) * 0.5f + 0.5f);
                float lagoon = 11.0f * smooth(0.52f, 0.62f, t);
                depth = lerp(depth, Math.min(depth, rim + lagoon), table);
            }
            // pinnacles (bommies) climbing out of the deep, in groups, no two of a height
            float group = smooth(-0.10f, 0.35f, n.noise2(wx / 190.0f + 233.0f, wz / 190.0f - 31.0f));
            if (group > 0.0f) {
                float rise = pinnacle(n, wx, wz, 72.0f, 0.55f, 4.0f, 11.0f, 700.0f) * group * outer;
                if (rise > 0.0f) {
                    float tip = 24.0f + 26.0f * n.noise2(wx / 64.0f + 41.0f, wz / 64.0f + 13.0f);
                    depth = lerp(depth, Math.min(depth, Math.max(8.0f, tip)), rise);
                }
            }
            // low coral ridges and sand waves on the open floor
            float wave = 1.0f - Math.abs(n.noise2(x / 52.0f + 301.0f, z / 52.0f - 21.0f));
            depth -= smooth(0.70f, 0.95f, wave) * 5.0f * smooth(-0.1f, 0.3f, n.noise2(wx / 170.0f - 5.0f, wz / 170.0f + 91.0f)) * outer * (1.0f - table);
        }
        // blue holes in the shelf
        if (f < 0.35f && dn > 40.0f) {
            float hole = pinnacle(n, wx, wz, 520.0f, 0.30f, 15.0f, 13.0f, -900.0f);
            if (hole > 0.0f) {
                float gate = smooth(40.0f, 75.0f, dn) * (1.0f - smooth(0.10f, 0.30f, f));
                float rim = smooth(0.0f, 0.10f, hole) * (1.0f - smooth(0.10f, 0.30f, hole));
                depth = lerp(depth, Math.min(depth, 4.5f), rim * gate);
                depth = lerp(depth, Math.max(depth, 58.0f), smooth(0.22f, 0.62f, hole) * gate);
            }
        }
        return depth;
    }

    /**
     * Round steep-sided pillars or holes, at most one in each cell of a jittered grid: 1 on the flat middle, 0 outside. {@code share} of the cells hold
     * one, its radius is {@code r0} to {@code r0 + r1} blocks (which must stay under a fifth of a cell, so the four cells around a column are enough).
     */
    static float pinnacle(NoiseGenerator n, int wx, int wz, float cell, float share, float r0, float r1, float salt) {
        float px = wx + n.noise2(wx / 21.0f + salt, wz / 21.0f - 7.0f) * 3.5f;
        float pz = wz + n.noise2(wx / 21.0f - 53.0f, wz / 21.0f + salt) * 3.5f;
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
                if (t > best) best = t;
            }
        }
        // a flat top over the inner 45 percent, then a wall that eases out at the foot
        return best <= 0.0f ? 0.0f : smooth(0.0f, 0.55f, best);
    }

    // ------------------------------------------------------------------ Lukewarm Ocean: grassy plateaus

    /** Broad flat-topped plateaus in steps of nine to thirteen blocks, their winding edges steep, with flat sandy channels between them. */
    static float lukewarm(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float x = wx + n.noise2(wx / 90.0f + 15.0f, wz / 90.0f - 83.0f) * 26.0f;
        float z = wz + n.noise2(wx / 90.0f - 67.0f, wz / 90.0f + 37.0f) * 26.0f;
        float q = n.noise2(x / 230.0f + 171.0f, z / 230.0f - 9.0f) * 0.72f + n.noise2(x / 84.0f - 3.0f, z / 84.0f + 141.0f) * 0.28f;
        // how high the plateau country stands over the open floor: 0 in the channels, up to 42 blocks on the highest tables
        float lift = smooth(-0.30f, 0.62f, q) * lerp(9.0f, 42.0f, f) * off;
        float depth = base(1, f) - lift;
        // steps: the ground is drawn onto shelves; where the edges run is bent by a slow and a fine wave, so no two steps lie side by side in parallel
        float step = 11.0f + 2.0f * n.noise2(wx / 300.0f - 41.0f, wz / 300.0f + 111.0f);
        float bend = n.noise2(wx / 105.0f + 33.0f, wz / 105.0f - 57.0f) * 5.0f + n.noise2(wx / 17.0f - 21.0f, wz / 17.0f + 3.0f) * 0.9f;
        float s = (depth + bend) / step;
        float fl = (float) Math.floor(s);
        float stepped = (fl + smooth(0.30f, 0.70f, s - fl)) * step - bend * 0.35f;
        depth = lerp(depth, stepped, 0.92f * off);
        return Math.max(5.0f, depth + n.noise2(wx / 26.0f + 61.0f, wz / 26.0f + 19.0f) * 0.7f);
    }

    // ------------------------------------------------------------------ Ocean: kelp banks

    /** Rolling hills with broad banks that come up into the light (where the kelp forests stand), craggy reefs along winding lines, and narrow ravines. */
    static float kelp(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float depth = base(2, f);
        float hills = n.noise2(wx / 150.0f - 101.0f, wz / 150.0f + 43.0f) * 10.0f + n.noise2(wx / 58.0f + 7.0f, wz / 58.0f - 129.0f) * 4.5f;
        depth += hills * lerp(0.35f, 1.0f, f) * off;
        // banks: their tops lie 20 to 32 blocks under the water, so the kelp reaches the surface from them
        float bank = smooth(-0.02f, 0.42f, n.noise2(wx / 285.0f + 203.0f, wz / 285.0f - 77.0f) * 0.85f + n.noise2(wx / 88.0f - 9.0f, wz / 88.0f + 51.0f) * 0.15f);
        float bankTop = 26.0f + hills * 0.45f;
        depth = lerp(depth, Math.min(depth, bankTop), bank * smooth(0.1f, 0.5f, f));
        // craggy reefs: masses of broken rock 6 to 18 blocks high, cut by gullies
        float mass = n.noise2(wx / 105.0f + 5.0f, wz / 105.0f + 311.0f) * 0.62f + n.noise2(wx / 43.0f - 59.0f, wz / 43.0f - 17.0f) * 0.30f + n.noise2(wx / 16.0f + 47.0f, wz / 16.0f - 23.0f) * 0.14f;
        float reef = smooth(0.20f, 0.36f, mass) * off;
        if (reef > 0.0f) {
            float gully = smooth(0.02f, 0.16f, Math.abs(n.noise2(wx / 47.0f + 311.0f, wz / 47.0f + 7.0f)));
            float crag = 0.62f + 0.55f * smooth(0.25f, 0.65f, mass) + 0.22f * n.noise2(wx / 7.0f - 3.0f, wz / 7.0f + 81.0f);
            depth -= reef * (0.25f + 0.75f * gully) * crag * lerp(5.0f, 17.0f, f);
        }
        // ravines: narrow, winding, 20 to 30 blocks deep
        float line = Math.abs(n.noise2(wx / 340.0f - 401.0f, wz / 340.0f + 19.0f) + n.noise2(wx / 70.0f + 13.0f, wz / 70.0f - 37.0f) * 0.10f);
        float open = smooth(0.0f, 0.3f, n.noise2(wx / 430.0f + 61.0f, wz / 430.0f + 131.0f));
        float cut = (1.0f - smooth(0.012f, 0.042f, line)) * open * smooth(0.25f, 0.6f, f);
        depth += cut * 26.0f;
        return Math.max(5.0f, depth);
    }

    // ------------------------------------------------------------------ Cold Ocean: the crags

    /** A dark rock country: long sharp ridges, groves of tall rock spires, and trenches with steep walls that go down to about 140 blocks. */
    static float crags(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float x = wx + n.noise2(wx / 170.0f + 91.0f, wz / 170.0f + 27.0f) * 38.0f;
        float z = wz + n.noise2(wx / 170.0f - 13.0f, wz / 170.0f - 117.0f) * 38.0f;
        float r1 = 1.0f - Math.abs(n.noise2(x / 205.0f + 19.0f, z / 205.0f - 63.0f));
        float r2 = 1.0f - Math.abs(n.noise2(x / 78.0f - 45.0f, z / 78.0f + 9.0f));
        float r3 = 1.0f - Math.abs(n.noise2(wx / 31.0f + 4.0f, wz / 31.0f + 93.0f));
        float ridge = r1 * r1 * (30.0f + 13.0f * r2 * r2) + r2 * r2 * 7.0f * r1 + r3 * r3 * 3.0f * r1;
        float depth = base(3, f) + 9.0f * f - ridge * lerp(0.16f, 1.0f, f) * off;
        // spires: groves of them, 15 to 55 blocks tall, thin and steep, their tips well under the water
        float grove = smooth(-0.05f, 0.22f, n.noise2(wx / 370.0f - 211.0f, wz / 370.0f + 157.0f));
        if (grove > 0.0f && f > 0.3f) {
            float s = spire(n, wx, wz) * grove * smooth(0.3f, 0.7f, f);
            if (s > 0.0f) depth = Math.max(Math.min(depth, 13.0f), depth - s);
        }
        // trenches
        float line = Math.abs(n.noise2(wx / 940.0f + 33.0f, wz / 940.0f - 271.0f) + n.noise2(wx / 160.0f - 77.0f, wz / 160.0f + 23.0f) * 0.05f);
        float deep = smooth(0.80f, 1.0f, f) * (1.0f - smooth(0.030f, 0.075f, line));
        if (deep > 0.0f) {
            float bed = 139.0f + n.noise2(wx / 46.0f + 29.0f, wz / 46.0f - 11.0f) * 3.0f;
            depth = lerp(depth, bed, deep);
        }
        return depth;
    }

    /**
     * Rock spires: how many blocks one stands above the floor at a column (0 where none). One per cell of 33 blocks at most, thick in
     * some places and missing in others; a steep cone with a buttressed
     * foot, 15 to 55 blocks tall, that leans a little (its flanks are not equally steep).
     */
    static float spire(NoiseGenerator n, int wx, int wz) {
        final float cell = 33.0f;
        float px = wx + n.noise2(wx / 12.0f + 17.0f, wz / 12.0f - 91.0f) * 2.2f;
        float pz = wz + n.noise2(wx / 12.0f - 67.0f, wz / 12.0f + 35.0f) * 2.2f;
        int ci = (int) Math.floor(px / cell - 0.5f);
        int cj = (int) Math.floor(pz / cell - 0.5f);
        float best = 0.0f;
        for (int j = cj; j <= cj + 1; j++) {
            for (int i = ci; i <= ci + 1; i++) {
                float u = n.noise2(i * 39.1f + 607.0f, j * 27.7f - 45.1f) * 0.5f + 0.5f;
                if (u < 0.52f - 0.34f * n.noise2((i * cell) / 120.0f + 83.0f, (j * cell) / 120.0f - 19.0f)) continue;
                float jx = n.noise2(i * 57.7f - 3.1f, j * 33.1f + 401.3f) * 0.27f;
                float jz = n.noise2(i * 43.3f + 19.7f, j * 63.9f - 307.9f) * 0.27f;
                float v = n.noise2(i * 21.1f - 509.0f, j * 51.7f + 13.1f) * 0.5f + 0.5f;
                float r = 4.0f + 8.5f * v;
                float dx = px - (i + 0.5f + jx) * cell;
                float dz = pz - (j + 0.5f + jz) * cell;
                float dist = (float) Math.sqrt(dx * dx + dz * dz);
                // leaning: the side toward one direction is drawn out by up to 35 percent
                float lean = dist > 0.01f ? (dx * jx + dz * jz) / (dist * 0.38f) : 0.0f;
                float t = 1.0f - dist / (r * (1.0f + 0.35f * lean));
                if (t <= 0.0f) continue;
                float h = (10.0f + 58.0f * v) * (0.35f * t + 0.65f * t * t * (1.6f - 0.6f * t));
                if (h > best) best = h;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ Breakaway Ocean: where the ice breaks up

    /** Glacier country under water: low winding moraine ridges, banks of till, and the long furrows drifting icebergs ploughed into the shallower ground. */
    static float breakaway(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float swell = n.noise2(wx / 330.0f - 21.0f, wz / 330.0f + 303.0f);
        float depth = base(4, f) + swell * lerp(3.0f, 15.0f, f) * off;
        // banks that lie 34 to 44 blocks deep
        float bank = smooth(0.12f, 0.50f, n.noise2(wx / 410.0f + 71.0f, wz / 410.0f + 87.0f));
        depth = lerp(depth, Math.min(depth, 39.0f + swell * 5.0f), bank * smooth(0.15f, 0.6f, f));
        // moraines: single rounded ridges in long bows
        float bow = Math.abs(n.noise2(wx / 290.0f + 501.0f, wz / 290.0f - 33.0f) + n.noise2(wx / 62.0f + 3.0f, wz / 62.0f + 45.0f) * 0.07f);
        float moraine = (1.0f - smooth(0.0f, 0.10f, bow)) * smooth(-0.25f, 0.2f, n.noise2(wx / 260.0f - 7.0f, wz / 260.0f - 191.0f));
        depth -= moraine * lerp(3.0f, 13.0f, f) * off;
        // furrows: two sets, nearly straight, each a rounded trough of two to four blocks with a low lip; none on the deepest ground
        float shallowEnough = 1.0f - smooth(58.0f, 80.0f, depth);
        if (shallowEnough > 0.0f) {
            float a = wx * 0.819f + wz * 0.574f, b = wz * 0.819f - wx * 0.574f;
            float bend = n.noise2(wx / 210.0f - 3.0f, wz / 210.0f + 91.0f) * 24.0f;
            float g1 = Math.abs(n.noise2(a / 260.0f + 9.0f, (b + bend) / 47.0f - 5.0f));
            float g2 = Math.abs(n.noise2((a * 0.9f + b * 0.44f) / 230.0f - 77.0f, (b * 0.9f - a * 0.44f + bend) / 58.0f + 13.0f));
            float g = Math.min(g1, g2 + 0.03f);
            // a berg touches ground, digs in, lifts off again: the furrows come and go along their length
            float dug = smooth(-0.05f, 0.35f, n.noise2(wx / 120.0f + 61.0f, wz / 120.0f - 29.0f));
            float furrow = (3.6f * (1.0f - smooth(0.0f, 0.15f, g)) - 1.0f * smooth(0.12f, 0.20f, g) * (1.0f - smooth(0.20f, 0.36f, g))) * dug;
            depth += furrow * shallowEnough * off;
        }
        return Math.max(5.0f, depth);
    }

    // ------------------------------------------------------------------ Arctic Serene: glacial troughs

    /** Calm, wide forms: U-shaped troughs with flat silt floors that winding ice streams carved, between smooth banks with long rounded rock backs on them. */
    static float arctic(NoiseGenerator n, int wx, int wz, float dn, float f, float off) {
        float depth = base(5, f);
        float x = wx + n.noise2(wx / 260.0f + 65.0f, wz / 260.0f - 149.0f) * 45.0f;
        float z = wz + n.noise2(wx / 260.0f - 39.0f, wz / 260.0f + 211.0f) * 45.0f;
        float v = Math.abs(n.noise2(x / 880.0f + 121.0f, z / 880.0f - 87.0f) + n.noise2(x / 310.0f - 57.0f, z / 310.0f + 5.0f) * 0.16f);
        // 1 on the banks, 0 on a trough's floor, a smooth U-shaped wall between; troughs open into wide basins where no bank stands
        float country = smooth(-0.35f, 0.15f, n.noise2(wx / 1250.0f + 31.0f, wz / 1250.0f + 173.0f));
        float bank = NovigenTerrain.smoother(0.05f, 0.27f, v) * country;
        float bankDepth = 50.0f + n.noise2(wx / 380.0f - 15.0f, wz / 380.0f - 51.0f) * 12.0f;
        depth = lerp(depth, lerp(depth + 5.0f * f, Math.min(depth, bankDepth), bank), smooth(0.1f, 0.6f, f));
        // whalebacks: rounded rock backs, twice as long as wide, on the banks
        float a = wx * 0.602f + wz * 0.799f, b = wz * 0.602f - wx * 0.799f;
        float g = n.noise2(a / 130.0f + 11.0f, b / 60.0f - 27.0f);
        float back = smooth(0.05f, 0.75f, g);
        depth -= back * 10.0f * Math.max(bank, 1.0f - f) * off;
        return Math.max(5.0f, depth + n.noise2(wx / 70.0f + 23.0f, wz / 70.0f + 67.0f) * 1.2f);
    }
}
