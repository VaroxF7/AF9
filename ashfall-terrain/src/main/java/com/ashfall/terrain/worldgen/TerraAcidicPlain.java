package com.ashfall.terrain.worldgen;

import java.util.concurrent.ConcurrentHashMap;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The Acidic Plain: an island of its own far out in the ocean, as the mushroom island of the game is. A plain in low red terraces, a mountain of pale columns on one side and small
 * pale outcrops, and from the lake in its middle rivers of Ribben Lites ({@link com.ashfall.terrain.TerraRibbenBlocks}) that wind through it, part and join again, and run out into the sea.
 * There the red goes on as coloured water in the shape of the river, wider and thinner until it is gone.
 *
 * <p>At most one in each cell of {@link #CELL} blocks, where the sea is open enough for it. One object per world, a pure function of the seed: real chunks, the biome layer and
 * SeedGen ask the same one. The GPU kernels do not know the island, so the areas it reaches are computed on the CPU ({@link #reaches}).
 */
public final class TerraAcidicPlain {

    /** At most one island per cell of this many blocks. */
    static final int CELL = 5120;
    /** Share of the cells that have one where their seas are open enough, which most are. */
    private static final float SHARE = 0.5f;
    /** Outside this radius nothing is changed. */
    static final float REACH = 740.0f;
    /** No island this close to the world's origin. */
    static final int FROM_ORIGIN = 1200;
    /** Every island ends inside this radius. */
    static final float LAND_RADIUS = 470.0f;
    private static final int TRIES = 90;
    /** The radius an island has where the sea has room for it, and the least one. */
    private static final float SMALLEST = 175.0f, LARGEST = 325.0f;
    /** What the bays and capes add to the radius at most, as a share of it, and the water left between them and any other coast. */
    private static final float CAPES = 1.34f, STRAIT = 95.0f;
    /** The island keeps out of the polar seas. */
    static final double COLDEST = -0.34;

    /** What the island needs to know of the world without it. */
    interface Sea {
        /** Blocks from the coast, negative at sea. */
        float coast(int x, int z);

        double temperature(int x, int z);

        /** True where another landmass has the ground. */
        boolean taken(int x, int z);
    }

    private static final int MOST_RIVERS = 5;

    /** One island: its middle, the radius of its coast without the bays and capes, and what is drawn from its hash. */
    static final class Site {
        final int x, z;
        final float radius;
        final long hash;
        /** the rivers: how many, the direction each sets out in, and a number of its own */
        final int rivers;
        final float[] course = new float[MOST_RIVERS], own = new float[MOST_RIVERS];
        /** the pale rocks: x, z, radius, height of each; the first one is the mountain */
        final float[][] rocks;

        Site(int x, int z, float room, long hash) {
            this.x = x;
            this.z = z;
            this.hash = hash;
            this.radius = Math.min(SMALLEST + (LARGEST - SMALLEST) * (0.45f + 0.55f * unit(1)), (room - STRAIT) / CAPES);
            this.rivers = 3 + (int) (unit(2) * 2.99f);
            float turn = unit(3) * 6.2831853f, step = 6.2831853f / this.rivers;
            for (int i = 0; i < this.rivers; i++) {
                this.course[i] = turn + step * (i + (unit(10 + i) - 0.5f) * 0.36f);
                this.own[i] = unit(20 + i) * 900.0f;
            }
            int count = 13 + (int) (unit(4) * 7.0f);
            this.rocks = new float[count][];
            for (int i = 0; i < count; i++) {
                // between two rivers, so no river has to cut through one
                int gap = i % this.rivers;
                float next = gap + 1 < this.rivers ? this.course[gap + 1] : this.course[0] + 6.2831853f;
                float a = this.course[gap] + (next - this.course[gap]) * (i == 0 ? 0.5f : 0.25f + 0.5f * unit(30 + i)), far = this.radius * (i == 0 ? 0.44f : 0.30f + 0.55f * unit(40 + i));
                boolean big = i == 0;
                this.rocks[i] = new float[] {x + (float) Math.cos(a) * far, z + (float) Math.sin(a) * far, big ? 58.0f + 22.0f * unit(50) : 8.0f + 20.0f * unit(100 + i) * unit(70 + i),
                        big ? 40.0f + 18.0f * unit(60) : 4.0f + 14.0f * unit(130 + i) * unit(130 + i)};
            }
        }

        private float unit(int part) {
            return (mix(this.hash + part * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24);
        }

        float distance(int wx, int wz) {
            float dx = wx - this.x, dz = wz - this.z;
            return (float) Math.sqrt(dx * dx + dz * dz);
        }
    }

    /** What the island is at a column. */
    static final class Ground {
        /** Height over the sea level, negative under water. */
        float height;
        /** Blocks from the coast, negative at sea; the river mouths do not count. */
        float inland;
        /** Blocks from the edge of the red water, negative in it; it runs on under the open sea. */
        float river;
        /** How red the water of the sea is here, 0 to 1. */
        float red;
        /** How much of the pale rock stands here: 0 none, 1 all rock. */
        float rock;
        /** The height of the ground without its pale rocks. */
        float plain;

        boolean land() {
            return this.height >= -0.5f;
        }

        /** Whether the water of this column is Ribben Lites rather than coloured sea water: up to the mouth. */
        boolean liquid;
    }

    private static final Object NONE = new Object();

    private final long seed;
    private final Sea sea;
    private final NoiseGenerator n;
    private final ConcurrentHashMap<Long, Object> sites = new ConcurrentHashMap<>();

    TerraAcidicPlain(long seed, NoiseGenerator noise, Sea sea) {
        this.seed = seed;
        this.n = noise;
        this.sea = sea;
    }

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    /** The island of a cell, or null. It lies whole in its cell with everything it changes, so no other cell needs to be asked. */
    Site site(int i, int j) {
        long key = ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        Object known = this.sites.get(key);
        if (known == null) {
            Site s = search(i, j, key);
            this.sites.put(key, known = s == null ? NONE : s);
        }
        return known == NONE ? null : (Site) known;
    }

    private Site search(int i, int j, long key) {
        long h = mix(this.seed ^ key * 0x9E3779B97F4A7C15L ^ 0x5249424245AL);
        if ((h >>> 40) / (float) (1 << 24) > SHARE) return null;
        int room = CELL - 2 * (int) REACH - 16;
        int bx = 0, bz = 0;
        float best = 0.0f;
        for (int t = 0; t < TRIES; t++) {
            long r = mix(h + t);
            int x = i * CELL + (int) REACH + 8 + (int) ((r & 0xFFFFFF) * (long) room >> 24), z = j * CELL + (int) REACH + 8 + (int) ((r >>> 24 & 0xFFFFFF) * (long) room >> 24);
            if (Math.hypot(x, z) < FROM_ORIGIN || this.sea.taken(x, z)) continue;
            float open = openness(x, z, best);
            if (open >= CAPES * SMALLEST + STRAIT && open > best && this.sea.temperature(x, z) > COLDEST) {
                best = open;
                bx = x;
                bz = z;
            }
        }
        return best <= 0.0f ? null : new Site(bx, bz, best, mix(h ^ 0x15AL));
    }

    /** The distance to the nearest coast, or 0 when it is no better than {@code least} or another landmass has the place. */
    private float openness(int x, int z, float least) {
        float open = -this.sea.coast(x, z);
        if (open <= least) return 0.0f;
        for (int k = 0; k < 16; k++) { // the distance is a guess of the noise: look round as well
            double a = k * Math.PI / 8.0;
            float far = (k & 1) == 0 ? 210.0f : 400.0f;
            int px = x + (int) Math.round(Math.cos(a) * far), pz = z + (int) Math.round(Math.sin(a) * far);
            if (this.sea.taken(px, pz)) return 0.0f;
            open = Math.min(open, far - this.sea.coast(px, pz));
            if (open <= least) return 0.0f;
        }
        return open;
    }

    /** The island whose surroundings a column lies in (within {@link #REACH} of its middle), or null (nearly everywhere). */
    Site at(int wx, int wz) {
        // the last cell a thread asked for: a chunk asks thousands of times for the same
        Last last = LAST.get();
        int i = Math.floorDiv(wx, CELL), j = Math.floorDiv(wz, CELL);
        if (last.owner != this || last.i != i || last.j != j) {
            last.site = site(i, j);
            last.owner = this;
            last.i = i;
            last.j = j;
        }
        Site s = last.site;
        if (s == null) return null;
        float dx = wx - s.x, dz = wz - s.z;
        return dx * dx + dz * dz < REACH * REACH ? s : null;
    }

    private static final class Last {
        TerraAcidicPlain owner;
        int i, j;
        Site site;
    }

    private static final ThreadLocal<Last> LAST = ThreadLocal.withInitial(Last::new);

    /** Whether any column of an area lies in the surroundings of an island (what the GPU kernels cannot compute). */
    boolean reaches(int x0, int z0, int width, int height) {
        for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x0 + width - 1, CELL); i++) {
            for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z0 + height - 1, CELL); j++) {
                Site s = site(i, j);
                if (s == null) continue;
                double dx = Math.max(0, Math.max(x0 - s.x, s.x - (x0 + width - 1)));
                double dz = Math.max(0, Math.max(z0 - s.z, s.z - (z0 + height - 1)));
                if (dx * dx + dz * dz < REACH * REACH) return true;
            }
        }
        return false;
    }

    /** The middle of the island nearest to a place among the cells up to {@code cells} away, or null. */
    int[] nearest(int wx, int wz, int cells) {
        int ci = Math.floorDiv(wx, CELL), cj = Math.floorDiv(wz, CELL);
        Site best = null;
        for (int i = ci - cells; i <= ci + cells; i++) {
            for (int j = cj - cells; j <= cj + cells; j++) {
                Site s = site(i, j);
                if (s != null && (best == null || s.distance(wx, wz) < best.distance(wx, wz))) best = s;
            }
        }
        return best == null ? null : new int[] {best.x, best.z};
    }

    // ------------------------------------------------------------------ the ground

    private static final ThreadLocal<Ground> GROUND = ThreadLocal.withInitial(Ground::new);
    private static final ThreadLocal<long[]> GROUND_AT = ThreadLocal.withInitial(() -> new long[] {Long.MIN_VALUE, 0L});

    /** The island at a column. The answer is one object per thread: read it before asking again. */
    Ground ground(Site s, int wx, int wz) {
        Ground g = GROUND.get();
        long[] at = GROUND_AT.get();
        long key = ((long) wx << 32) ^ (wz & 0xFFFFFFFFL), who = s.hash ^ this.seed;
        if (at[0] == key && at[1] == who) return g;
        compute(s, wx, wz, g);
        at[0] = key;
        at[1] = who;
        return g;
    }

    /** Where the river's course points at this distance from the middle. Out at sea it runs on nearly straight. */
    private float course(Site s, int river, float r) {
        float own = s.own[river], shore = s.radius * 0.96f;
        float along = r < shore ? r : shore + (r - shore) * 0.22f;
        // calm where it leaves the lake, so the rivers do not cross there
        return s.course[river] + smooth(10.0f, 130.0f, r) * (0.46f * this.n.noise2(along / 170.0f + own, own * 0.7f) + 0.17f * this.n.noise2(along / 58.0f - own, 31.0f + own));
    }

    /** Blocks from the edge of the nearest red water, negative in it. {@code out} is how far out at sea the column lies (0 on land); there the river has no bed and spreads. */
    private float river(Site s, int wx, int wz, float r, float out) {
        float rough = this.n.noise2(wx / 13.0f + 71.0f, wz / 13.0f - 19.0f) * 1.3f;
        float lake = r - 25.0f - this.n.noise2(wx / 34.0f + 5.0f, wz / 34.0f - 77.0f) * 9.0f;
        float edge = lake + rough;
        if (r < 6.0f) return edge;
        float a = (float) Math.atan2(wz - s.z, wx - s.x);
        for (int i = 0; i < s.rivers; i++) {
            float here = course(s, i, r), bend = (course(s, i, r + 5.0f) - course(s, i, r - 5.0f)) * 0.1f * r;
            float d = a - here;
            d -= 6.2831853f * Math.round(d / 6.2831853f);
            if (Math.abs(d) > 1.6f) continue;
            float side = d * r / (float) Math.sqrt(1.0f + bend * bend);
            float own = s.own[i];
            float half = (3.2f + 5.0f * smooth(40.0f, s.radius, r)) * (1.0f + 0.32f * this.n.noise2(r / 47.0f + own, 5.0f)) + out * 0.05f;
            // here and there it parts around an island of sand and joins again
            float apart = smooth(0.12f, 0.55f, this.n.noise2(r / 74.0f - own, own * 1.3f)) * 17.0f * smooth(45.0f, 80.0f, r) * (1.0f - smooth(-30.0f, 20.0f, r - s.radius));
            float arm = Math.min(Math.abs(side - apart), Math.abs(side + apart)) - half * (1.0f - 0.26f * Math.min(1.0f, apart / 9.0f));
            edge = Math.min(edge, arm + rough);
        }
        return edge;
    }

    private void compute(Site s, int wx, int wz, Ground g) {
        float r = s.distance(wx, wz);
        // the coast: bays and capes of three sizes
        float ux = (wx - s.x) / Math.max(1.0f, r), uz = (wz - s.z) / Math.max(1.0f, r);
        float own = s.own[0];
        float coast = s.radius * (1.0f + 0.24f * this.n.noise2(ux * 1.15f + own, uz * 1.15f) + 0.12f * this.n.noise2(ux * 2.9f - own, uz * 2.9f + 7.0f))
                + this.n.noise2(wx / 74.0f + 3.0f, wz / 74.0f + 61.0f) * 17.0f + this.n.noise2(wx / 21.0f - 9.0f, wz / 21.0f + 4.0f) * 5.0f;
        float inland = coast - r;
        g.inland = inland;
        g.rock = 0.0f;
        float river = river(s, wx, wz, r, Math.max(0.0f, -inland));
        g.river = river;
        g.liquid = false;
        g.red = 0.0f;
        if (inland <= 0.0f) {
            sea(wx, wz, g);
            return;
        }
        // the plain: rises fast behind the beach, then slowly, with broad swells
        float broad = this.n.noise2(wx / 150.0f - 41.0f, wz / 150.0f + 13.0f);
        float h = 0.4f + (13.0f + 5.0f * broad) * (1.0f - (float) Math.exp(-inland / 95.0f)) + smooth(12.0f, 70.0f, inland)
                * (this.n.noise2(wx / 58.0f + 23.0f, wz / 58.0f - 5.0f) * 2.6f + this.n.noise2(wx / 24.0f - 3.0f, wz / 24.0f + 37.0f) * 0.7f);
        // the ground climbs toward the mountain long before its rocks begin
        float[] top = s.rocks[0];
        float mx = wx - top[0], mz = wz - top[1], md = (float) Math.sqrt(mx * mx + mz * mz) / (top[2] * 2.1f);
        if (md < 1.0f) h += 9.0f * smooth(1.0f, 0.15f, md) * smooth(0.0f, 60.0f, inland);
        if (river > 0.0f) h = TerraTerrain.smin(h, 0.5f + river * 0.17f + river * river * 0.0042f, 2.5f); // the valley of the river: no bank stands over the land behind it
        h = Math.max(h, 0.0f);
        // low steps with flat ground between them, their edges bent like the lines of a map
        float at = (h + 0.35f * this.n.noise2(wx / 11.0f + 67.0f, wz / 11.0f - 23.0f)) / 2.0f, base = (float) Math.floor(at);
        h = Math.max(0.0f, h * 0.12f + 0.88f * 2.0f * (base + smooth(0.30f, 0.70f, at - base)));
        g.plain = h;
        if (river <= 0.0f) {
            // the bed: shallow at the edge, deeper in the wide lower course
            float deep = 1.1f + Math.min(5.0f, -river * 0.62f) + this.n.noise2(wx / 17.0f + 9.0f, wz / 17.0f + 51.0f) * 0.7f;
            g.height = -Math.max(0.8f, deep);
            g.plain = g.height;
            g.liquid = inland > 7.0f + this.n.noise2(wx / 9.0f - 21.0f, wz / 9.0f + 3.0f) * 5.0f;
            g.red = 1.0f;
            return;
        }
        g.height = h;
        rocks(s, wx, wz, inland, river, g);
    }

    /** The sea round the island: a shelf that falls away slowly, the beds of the rivers in it, and the red that drifts out. */
    private void sea(int wx, int wz, Ground g) {
        float out = -g.inland;
        float fall = 0.7f + 0.115f * Math.min(out, 95.0f) + 0.55f * Math.max(0.0f, out - 95.0f) + this.n.noise2(wx / 39.0f + 29.0f, wz / 39.0f - 3.0f) * 1.1f * smooth(6.0f, 40.0f, out);
        float bed = smooth(2.0f, -5.0f, g.river) * 3.2f * (1.0f - smooth(25.0f, 80.0f, out));
        g.height = -Math.max(0.7f, fall + bed);
        g.plain = g.height;
        // the plume keeps the shape of the river; it frays, widens and thins out over some 110 blocks, and along the whole shore the water has a tinge of it
        float fray = this.n.noise2(wx / 31.0f - 7.0f, wz / 31.0f + 19.0f) * 0.11f + this.n.noise2(wx / 9.0f + 3.0f, wz / 9.0f - 31.0f) * 0.05f;
        float plume = (1.04f - out / 125.0f) * (1.0f - smooth(-2.0f - out * 0.02f, 7.0f + out * 0.11f, g.river));
        float shore = 0.52f * (1.0f - smooth(4.0f, 62.0f, out));
        float red = Math.max(plume, shore);
        g.red = red <= 0.02f ? 0.0f : Math.max(0.0f, Math.min(1.0f, red + fray));
    }

    /** Pale rock in upright columns: every column is one cell of a lattice with a flat top, higher towards the middle of its outcrop. */
    private void rocks(Site s, int wx, int wz, float inland, float river, Ground g) {
        for (int i = 0; i < s.rocks.length; i++) {
            float[] o = s.rocks[i];
            float dx = wx - o[0], dz = wz - o[1], reach = o[2] * 1.45f;
            if (dx * dx + dz * dz > reach * reach) continue;
            // the cell this column belongs to
            float size = i == 0 ? 6.4f : 3.6f;
            int gx = (int) Math.floor(wx / size), gz = (int) Math.floor(wz / size);
            float near = Float.MAX_VALUE, cx = 0.0f, cz = 0.0f, lot = 0.0f;
            for (int a = gx - 1; a <= gx + 1; a++) {
                for (int b = gz - 1; b <= gz + 1; b++) {
                    long h = mix(s.hash ^ (a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL));
                    float px = (a + 0.15f + 0.7f * (h >>> 40 & 0xFFF) / 4096.0f) * size, pz = (b + 0.15f + 0.7f * (h >>> 52) / 4096.0f) * size;
                    float d = (wx - px) * (wx - px) + (wz - pz) * (wz - pz);
                    if (d < near) {
                        near = d;
                        cx = px;
                        cz = pz;
                        lot = (h >>> 28 & 0xFFF) / 4096.0f;
                    }
                }
            }
            float ox = cx - o[0], oz = cz - o[1];
            float q = (float) Math.sqrt(ox * ox + oz * oz) / o[2] * (1.0f + 0.26f * this.n.noise2(cx / 33.0f + 11.0f, cz / 33.0f - 47.0f));
            if (q >= 1.0f) continue;
            // a shoulder all round, and the peak off its middle
            float up = 0.42f * smooth(1.0f, 0.62f, q) + 0.58f * smooth(0.72f, 0.10f, q);
            float top = o[3] * up * (0.78f + 0.44f * lot);
            top *= smooth(4.0f, 16.0f, inland) * smooth(2.0f, 12.0f, river);
            if (top < 1.4f) continue;
            float height = g.plain + Math.round(top);
            if (height > g.height) {
                g.height = height;
                g.rock = Math.max(g.rock, Math.min(1.0f, 0.4f + top / 8.0f));
            }
        }
    }

    private static float smooth(float edge0, float edge1, float v) {
        return TerraTerrain.smooth(edge0, edge1, v);
    }

    /**
     * The ground height of a column near an island.
     *
     * @param natural the height of the ordinary sea floor there
     */
    float height(Site s, int wx, int wz, float natural, int seaLevel) {
        Ground g = ground(s, wx, wz);
        if (g.inland > 0.0f) return seaLevel + g.height;
        // the higher of the two floors, rounded where they meet; an islet of the ordinary sea stands only at some distance
        float floor = -TerraTerrain.smin(-natural, -(seaLevel + g.height), 9.0f);
        return Math.min(floor, seaLevel - 1.0f + Math.max(0.0f, -g.inland - 40.0f) * 0.9f);
    }
}
