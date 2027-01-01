package com.ashfall.terrain.worldgen;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * The river network: every river starts in a hollow inland, runs down to the sea, and joins the rivers it meets. It never crosses one.
 *
 * <p>There is one node per cell of {@link #CELL} blocks. Each land node drains along the cheapest way to the sea (round the mountains where there is one), so the
 * nodes form trees with their roots in the sea. Two edges of the grid never cross: of the two diagonals of four neighbouring nodes only the shorter one can carry
 * a river. An edge is drawn as a curve that turns into the direction of the river it joins, bent by smooth displacement and by meanders on flat land. The more
 * springs drain through it, the wider it is.
 *
 * <p>What the terrain asks is {@link #at}: the distance to the nearest bank and the shape of the channel there. The terrain only ever takes ground away by it
 * ({@code TerraTerrain.carveChannel}), so where a river meets another river, a pond, a swamp or the sea, the deeper bed stays and no bank stands in the water.
 *
 * <p>All of it is a pure function of the world's noise and continents, computed on demand and kept in caches that never change an answer: real chunks, SeedGen and
 * the biome layer see the same rivers. The GPU kernels take the four numbers of a column from here.
 */
public final class TerraRivers {

    /** Side of the cells with one node each. */
    static final int CELL = 448;
    /** Farther than this from the bank (in blocks) a river changes nothing. */
    static final float REACH = 320.0f;
    /** Rivers are followed this far out into the sea, so the bed runs out on the sea floor. */
    private static final float SEA_RUN = 130.0f;
    /** The drained springs are counted this many nodes upstream. */
    private static final int UPSTREAM = 12;
    /** So many nodes at most are searched for a way to the sea. */
    private static final int SEARCH = 1500;
    private static final double VERTEX_SPACING = 6.0;
    /** Segments per bounding circle. */
    private static final int GROUP = 8;
    /** Channels whose banks are this much farther than the nearest one still count for the shape, so it changes smoothly between two rivers. */
    private static final float BLEND = 6.0f;
    private static final int TILE = 32;
    private static final int TILE_SLOTS = 64;
    private static final int KEPT = 40_000;

    /**
     * The river at one column.
     *
     * @param bank   distance to the nearest bank in blocks: negative in the channel, at most {@link #REACH}
     * @param half   half the width of the channel there
     * @param bend   -1 on the inside of a bend (shallow, a gravel bar) to 1 on its outside (deep, a steep bank)
     * @param tunnel 0 under the open sky, 1 where the river runs through a mountain
     */
    public record Sample(float bank, float half, float bend, float tunnel) {
        static final Sample NONE = new Sample(REACH, 1.0f, 0.0f, 0.0f);

        /** Distance to the middle of the channel in units of its half width: below 1 is water. */
        public float edgeT() {
            return 1.0f + bank / half;
        }
    }

    private record Node(double x, double z, float coast, float mountain, boolean spring, boolean mouth) {}

    /** The curve of one river edge. {@code half} can be negative at a spring: there the valley has not reached the water table yet. */
    private static final class Course {
        double[] x, z;
        float[] half, bend, tunnel;
        /** per group of segments: bounding circle, narrowest and widest half width */
        double[] gx, gz, gr;
        float[] gmin, gmax;
        double minX, maxX, minZ, maxZ;
    }

    /** The groups of segments that can matter somewhere in a tile. */
    private record Tile(int x, int z, Course[] courses, int[] groups) {}

    private static final Course DRY = new Course();

    private final NoiseGenerator noise;
    private final ContinentalNoise continents;
    private final int settings;
    private final long salt;
    private final ConcurrentHashMap<Long, Node> nodes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> drains = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> flows = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Course> courses = new ConcurrentHashMap<>();
    private final AtomicReferenceArray<Tile> tiles = new AtomicReferenceArray<>(TILE_SLOTS * TILE_SLOTS);

    private TerraRivers(NoiseGenerator noise, ContinentalNoise continents, int settings) {
        this.noise = noise;
        this.continents = continents;
        this.settings = settings;
        long s = 0x5851F42D4C957F2DL;
        for (int i = 0; i < 8; i++) s = mix(s ^ Float.floatToRawIntBits(noise.noise2(i * 173.31f + 0.37f, i * -91.77f + 0.61f)));
        this.salt = s;
    }

    // ------------------------------------------------------------------------------------------------------------ the network of a world

    private static final Map<NoiseGenerator, TerraRivers> OTHERS = new WeakHashMap<>();

    private static int settings() {
        int s = TerraConfig.tectonicTerrain ? Float.floatToRawIntBits(TerraTectonics.massifScale()) : 1;
        s = s * 31 + (TerraConfig.archipelagoContinents ? Float.floatToRawIntBits(TerraConfig.sparseArchipelagoShare) : 1);
        return (s * 31 + TerraConfig.landmassOffsetX) * 31 + TerraConfig.landmassOffsetZ;
    }

    /** The rivers of the world with this terrain noise and these continents (null: a world without sea). */
    static TerraRivers of(NoiseGenerator noise, ContinentalNoise continents) {
        int settings = settings();
        TerraColumnCache cache = TerraColumnCache.of(noise);
        TerraRivers known;
        if (cache != null) {
            known = cache.rivers;
            if (known == null || known.continents != continents || known.settings != settings) cache.rivers = known = new TerraRivers(noise, continents, settings);
            return known;
        }
        synchronized (OTHERS) {
            known = OTHERS.get(noise);
            if (known == null || known.continents != continents || known.settings != settings) OTHERS.put(noise, known = new TerraRivers(noise, continents, settings));
            return known;
        }
    }

    /** The river at a column of the world with this noise and these continents. */
    public static Sample at(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz) {
        return of(noise, continents).sample(wx, wz);
    }

    /** The rivers of a block of columns (row-major, first column (x0, z0)) for the GPU kernels: bank, half width, bend and tunnel of each. */
    static float[] columns(NoiseGenerator noise, ContinentalNoise continents, int x0, int z0, int w, int h) {
        TerraRivers rivers = of(noise, continents);
        float[] out = new float[4 * w * h];
        java.util.stream.IntStream.range(0, h).parallel().forEach(row -> {
            for (int col = 0; col < w; col++) {
                Sample s = rivers.sample(x0 + col, z0 + row);
                int at = 4 * (row * w + col);
                out[at] = s.bank;
                out[at + 1] = s.half;
                out[at + 2] = s.bend;
                out[at + 3] = s.tunnel;
            }
        });
        return out;
    }

    /** {@link TerraTerrain#riverChannel} of a block of columns (row-major) for the GPU biome kernel; all 0 in a world without continents, which has no river biomes. */
    static float[] channels(NoiseGenerator noise, ContinentalNoise continents, int x0, int z0, int w, int h) {
        float[] out = new float[w * h];
        if (continents == null) return out;
        TerraRivers rivers = of(noise, continents);
        for (int i = 0; i < out.length; i++) out[i] = TerraTerrain.riverChannel(rivers.sample(x0 + i % w, z0 + i / w));
        return out;
    }

    private Sample sample(int wx, int wz) {
        TerraColumnCache.Area area = TerraColumnCache.area(this.noise, wx, wz);
        if (area == null) return compute(wx, wz);
        AtomicReferenceArray<Sample> known = area.rivers(this);
        int at = TerraColumnCache.at(wx, wz);
        Sample sample = known.getAcquire(at);
        if (sample == null) known.setRelease(at, sample = compute(wx, wz));
        return sample;
    }

    // ------------------------------------------------------------------------------------------------------------ nodes

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        return h ^ h >>> 33;
    }

    private long hash(int i, int j) {
        return mix(this.salt ^ i * 0x9E3779B97F4A7C15L ^ mix(j * 0xD1B54A32D192ED03L));
    }

    private static double unit(long h, int shift) {
        return (h >>> shift & 0xFFFF) / 65536.0;
    }

    private static long key(int i, int j) {
        return (long) i << 32 ^ j & 0xFFFFFFFFL;
    }

    private static <T> void keep(ConcurrentHashMap<Long, T> map, long key, T value) {
        if (map.size() > KEPT) map.clear();
        map.put(key, value);
    }

    private float coast(int x, int z) {
        if (this.continents == null) return 2000.0f;
        return TerraTerrain.effectiveCoast(this.noise, TerraTerrain.continentValue(this.continents, x + TerraConfig.landmassOffsetX, z + TerraConfig.landmassOffsetZ), x, z);
    }

    private float mountain(int x, int z, float coast) {
        float mask = TerraTerrain.mountainMask(this.noise, x, z);
        return mask <= 0.0f ? 0.0f : mask * TerraTerrain.coastFade(this.noise, x, z, coast);
    }

    /** One displacement for the whole world, so that rivers which meet are moved together: where a point of the network really lies. */
    private float shiftX(float fx, float fz) {
        return this.noise.noise2(fx / 640.0f + 11.3f, fz / 640.0f - 7.1f) * 95.0f + this.noise.noise2(fx / 230.0f - 3.7f, fz / 230.0f + 19.2f) * 44.0f
                + this.noise.noise2(fx / 80.0f + 41.0f, fz / 80.0f - 17.0f) * 9.0f + this.noise.noise2(fx / 27.0f - 5.0f, fz / 27.0f + 9.0f) * 2.0f;
    }

    private float shiftZ(float fx, float fz) {
        return this.noise.noise2(fx / 640.0f - 23.1f, fz / 640.0f + 14.8f) * 95.0f + this.noise.noise2(fx / 230.0f + 8.9f, fz / 230.0f - 12.4f) * 44.0f
                + this.noise.noise2(fx / 80.0f - 29.0f, fz / 80.0f + 53.0f) * 9.0f + this.noise.noise2(fx / 27.0f + 13.0f, fz / 27.0f - 21.0f) * 2.0f;
    }

    private Node node(int i, int j) {
        long key = key(i, j);
        Node known = this.nodes.get(key);
        if (known != null) return known;
        long h = hash(i, j);
        // the middle half of the cell: four neighbours always form a convex quadrilateral, so edges of the grid cannot cross
        double x = (i + 0.26 + 0.48 * unit(h, 0)) * CELL;
        double z = (j + 0.26 + 0.48 * unit(h, 16)) * CELL;
        int bx = (int) Math.round(x + shiftX((float) x, (float) z)), bz = (int) Math.round(z + shiftZ((float) x, (float) z));
        float coast = coast(bx, bz);
        float mountain = coast > 0.0f ? mountain(bx, bz, coast) : 0.0f;
        boolean spring = coast > 80.0f && mountain < 0.30f && unit(h, 32) < 0.78;
        // the sea takes all rivers; a world without one has a lake here and there for them
        boolean mouth = this.continents == null ? unit(h, 48) < 0.04 : coast <= 0.0f;
        known = new Node(x, z, coast, mountain, spring && !mouth, mouth);
        keep(this.nodes, key, known);
        return known;
    }

    /** Whether the diagonal from (i, j) to (i + di, j + dj) is the shorter one of its four nodes, the only one a river may take. */
    private boolean diagonalOpen(int i, int j, int di, int dj) {
        Node a = node(i, j), b = node(i + di, j + dj), c = node(i + di, j), d = node(i, j + dj);
        double own = square(a.x - b.x) + square(a.z - b.z), other = square(c.x - d.x) + square(c.z - d.z);
        return own < other;
    }

    private static double square(double v) {
        return v * v;
    }

    /** What it costs a river to run from a node to its neighbour: the length, uneven from place to place so that courses are no straight lines to the coast, and much more through rock where the massif keeps rivers out. */
    private double cost(int i, int j, int di, int dj) {
        Node from = node(i, j), to = node(i + di, j + dj);
        float hx = (float) ((from.x + to.x) * 0.5), hz = (float) ((from.z + to.z) * 0.5);
        int mx = Math.round(hx + shiftX(hx, hz)), mz = Math.round(hz + shiftZ(hx, hz));
        double rock = to.mouth ? 0.0 : Math.max(to.mountain, mountain(mx, mz, coast(mx, mz)));
        // about half of the massifs draw rivers in, the others turn them away
        float open = TerraTerrain.smooth(-0.2f, 0.0f, this.noise.noise2(hx / 1500.0f + 87.0f, hz / 1500.0f - 33.0f));
        double through = 1.0 - 0.6 * open * TerraTerrain.smooth(0.10f, 0.30f, (float) rock);
        long h = mix(hash(i, j) + hash(i + di, j + dj));
        return Math.hypot(to.x - from.x, to.z - from.z) * (0.7 + 1.1 * unit(h, 0)) * through + 5000.0 * (1.0 - open) * Math.max(0.0, rock - 0.10);
    }

    private record Step(int i, int j, int first, double cost) {}

    /**
     * Where a node drains to: 0..8 as (di + 1) + 3 * (dj + 1), 4 where the water stays (the sea, or land without any way out). It is the first step of the cheapest way
     * to the sea. The rest of that way is the cheapest one from there, so all nodes on it agree and no river ever runs in a circle or ends on land.
     */
    private int drain(int i, int j) {
        long key = key(i, j);
        Integer known = this.drains.get(key);
        if (known != null) return known;
        int first = 4;
        if (!node(i, j).mouth) {
            java.util.PriorityQueue<Step> open = new java.util.PriorityQueue<>(java.util.Comparator.comparingDouble(Step::cost).thenComparingInt(Step::i).thenComparingInt(Step::j));
            java.util.HashSet<Long> done = new java.util.HashSet<>();
            open.add(new Step(i, j, 4, 0.0));
            while (!open.isEmpty() && done.size() < SEARCH) {
                Step at = open.poll();
                if (!done.add(key(at.i, at.j))) continue;
                if (node(at.i, at.j).mouth) {
                    first = at.first;
                    break;
                }
                for (int code = 0; code < 9; code++) {
                    int di = code % 3 - 1, dj = code / 3 - 1;
                    if (code == 4 || done.contains(key(at.i + di, at.j + dj)) || di != 0 && dj != 0 && !diagonalOpen(at.i, at.j, di, dj)) continue;
                    open.add(new Step(at.i + di, at.j + dj, at.first == 4 ? code : at.first, at.cost + cost(at.i, at.j, di, dj)));
                }
            }
        }
        keep(this.drains, key, first);
        return first;
    }

    /** Whether the way from one node to another leads through sea so wide that a river ends in it. */
    private boolean openSea(int i, int j, int ti, int tj) {
        Node a = node(i, j), b = node(ti, tj);
        for (int k = 1; k < 8; k++) {
            float fx = (float) (a.x + (b.x - a.x) * k / 8.0), fz = (float) (a.z + (b.z - a.z) * k / 8.0);
            if (coast(Math.round(fx + shiftX(fx, fz)), Math.round(fz + shiftZ(fx, fz))) < -SEA_RUN) return true;
        }
        return false;
    }

    /** How many springs drain through a node; 0 for a dry one. */
    private int flow(int i, int j) {
        long key = key(i, j);
        Integer known = this.flows.get(key);
        if (known != null) return known;
        int flow = flow(i, j, UPSTREAM);
        keep(this.flows, key, flow);
        return flow;
    }

    private int flow(int i, int j, int depth) {
        Node node = node(i, j);
        if (node.mouth) return 0;
        int flow = node.spring ? 1 : 0;
        if (depth > 0) {
            for (int dj = -1; dj <= 1; dj++) {
                for (int di = -1; di <= 1; di++) {
                    if ((di != 0 || dj != 0) && drain(i + di, j + dj) == 8 - (di + 1 + 3 * (dj + 1))) flow += flow(i + di, j + dj, depth - 1);
                }
            }
        }
        return flow;
    }

    /** The inflow of a node with the most water, as the cell offset code of {@link #drain}; 4 when there is none. */
    private int mainInflow(int i, int j) {
        int best = 4, most = 0;
        for (int code = 0; code < 9; code++) {
            int di = code % 3 - 1, dj = code / 3 - 1;
            if (code == 4 || drain(i + di, j + dj) != 8 - code) continue;
            int flow = flow(i + di, j + dj);
            if (flow > most) {
                most = flow;
                best = code;
            }
        }
        return best;
    }

    private static float width(int flow) {
        return Math.min(14.0f, 3.0f + 1.9f * (float) Math.sqrt(flow));
    }

    /** Half the width of a river where it runs into a mountain: it narrows before the rock closes over it, to 4 to 11 blocks from bank to bank, so its cave is a tunnel. */
    private static float caveWidth(float half, float rock) {
        float narrow = Math.min(half, Math.min(5.5f, 2.0f + 0.25f * half));
        return TerraTerrain.lerp(half, narrow, TerraTerrain.smooth(0.10f, 0.24f, rock));
    }

    // ------------------------------------------------------------------------------------------------------------ courses

    /** The river that leaves the node of a cell, {@link #DRY} when there is none. */
    private Course course(int i, int j) {
        long key = key(i, j);
        Course known = this.courses.get(key);
        if (known != null) return known;
        known = trace(i, j);
        keep(this.courses, key, known);
        return known;
    }

    private Course trace(int i, int j) {
        int out = drain(i, j);
        if (out == 4) return DRY;
        int flow = flow(i, j);
        if (flow == 0) return DRY;
        int ti = i + out % 3 - 1, tj = j + out / 3 - 1;
        Node a = node(i, j), b = node(ti, tj);
        int next = drain(ti, tj);
        boolean toSea = b.coast <= 0.0f;
        boolean ends = !toSea && next == 4; // a lake, only in a world without sea or very far from it
        double dx = b.x - a.x, dz = b.z - a.z;
        double length = Math.hypot(dx, dz);
        // it leaves its node straight on, and arrives in the direction the river it joins leaves (less so where that is almost back again)
        double ex = dx, ez = dz;
        if (!toSea && next != 4) {
            Node c = node(ti + next % 3 - 1, tj + next / 3 - 1);
            double cx = c.x - b.x, cz = c.z - b.z, cl = Math.hypot(cx, cz);
            double turn = Math.max(0.5, (1.0 + (dx * cx + dz * cz) / (length * cl)) * 0.5);
            ex = cx / cl * length * turn;
            ez = cz / cl * length * turn;
        }
        int count = (int) Math.ceil(length * 1.15 / VERTEX_SPACING) + 1;
        double[] x = new double[count], z = new double[count];
        long h = hash(i, j);
        double wave = 105.0 + 90.0 * unit(h, 8), phase = unit(h, 24) * 2.0 * Math.PI;
        for (int k = 0; k < count; k++) {
            double t = k / (double) (count - 1), t2 = t * t, t3 = t2 * t;
            double h00 = 2 * t3 - 3 * t2 + 1, h10 = t3 - 2 * t2 + t, h01 = 3 * t2 - 2 * t3, h11 = t3 - t2;
            double px = h00 * a.x + h10 * dx + h01 * b.x + h11 * ex;
            double pz = h00 * a.z + h10 * dz + h01 * b.z + h11 * ez;
            double d00 = 6 * t2 - 6 * t, d10 = 3 * t2 - 4 * t + 1, d11 = 3 * t2 - 2 * t;
            double tx = d00 * a.x + d10 * dx - d00 * b.x + d11 * ex, tz = d00 * a.z + d10 * dz - d00 * b.z + d11 * ez;
            double tl = Math.max(1.0e-6, Math.hypot(tx, tz));
            // meanders on flat land, none at the nodes, where the next river goes on
            float fx = (float) px, fz = (float) pz;
            double along = t * length;
            double calm = TerraTerrain.smooth(-0.35f, 0.45f, this.noise.noise2(fx / 900.0f - 41.0f, fz / 900.0f + 63.0f));
            double swing = (0.5 + 0.5 * calm) * wave * 0.21 * TerraTerrain.smooth(0.0f, 110.0f, (float) Math.min(along, length - along));
            double bow = Math.sin(along / wave * 2.0 * Math.PI + phase + this.noise.noise2((float) (along / 260.0) + (h & 1023), 7.0f) * 2.2);
            px += -tz / tl * swing * bow;
            pz += tx / tl * swing * bow;
            fx = (float) px;
            fz = (float) pz;
            x[k] = px + shiftX(fx, fz);
            z[k] = pz + shiftZ(fx, fz);
        }

        int mainIn = mainInflow(i, j);
        // the first river, or the first one after a stretch of open sea in which the river before it has ended
        boolean head = mainIn == 4 || openSea(i + mainIn % 3 - 1, j + mainIn / 3 - 1, i, j);
        boolean main = !toSea && mainInflow(ti, tj) == 8 - out;
        float own = width(flow), joined = toSea || !main ? own : width(flow(ti, tj));
        float[] half = new float[count], bend = new float[count], tunnel = new float[count];
        int used = count;
        double run = 0.0;
        for (int k = 0; k < count; k++) {
            if (k > 0) run += Math.hypot(x[k] - x[k - 1], z[k] - z[k - 1]);
            int bx = (int) Math.round(x[k]), bz = (int) Math.round(z[k]);
            float fx = (float) x[k], fz = (float) z[k];
            float t = k / (float) (count - 1);
            float coast = coast(bx, bz);
            if (coast < -SEA_RUN) {
                used = k;
                break;
            }
            float w = TerraTerrain.lerp(own, joined, TerraTerrain.smooth(0.6f, 1.0f, t));
            // narrows and broads, now and then a wide slow pool
            w *= 0.72f + 0.62f * (this.noise.noise2(fx / 150.0f - 17.0f, fz / 150.0f + 43.0f) * 0.5f + 0.5f);
            w *= 0.85f + 0.3f * (this.noise.noise2(fx / 38.0f + 13.0f, fz / 38.0f - 71.0f) * 0.5f + 0.5f);
            w += TerraTerrain.riverPool(this.noise, bx, bz) * Math.min(5.0f, 0.6f * own);
            if (this.continents != null) w *= 1.0f + 0.9f * (1.0f - TerraTerrain.smooth(0.0f, 240.0f, coast)); // the mouth widens
            // a spring: first only a hollow in the ground that deepens until it reaches the water
            if (head) w = TerraTerrain.lerp(-110.0f, w, (float) Math.sqrt(TerraTerrain.smooth(0.0f, 200.0f, (float) run)));
            if (ends) w += 14.0f * TerraTerrain.smooth(0.82f, 1.0f, t); // no way out: a lake
            float rock = mountain(bx, bz, coast);
            half[k] = caveWidth(w, rock);
            tunnel[k] = TerraTerrain.smooth(0.18f, 0.32f, rock);
        }
        if (used < 2) return DRY;
        if (used == count && next != 4 && !toSea) used = cut(x, z, used, i, j, ti, tj, flow);
        for (int k = 0; k < used; k++) {
            int k0 = Math.max(0, k - 4), k1 = Math.min(used - 1, k + 4);
            double ux = x[k] - x[k0], uz = z[k] - z[k0], vx = x[k1] - x[k], vz = z[k1] - z[k];
            double ul = Math.hypot(ux, uz), vl = Math.hypot(vx, vz);
            if (ul < 1.0 || vl < 1.0) continue;
            double turn = Math.atan2(ux * vz - uz * vx, ux * vx + uz * vz); // over about 24 blocks
            bend[k] = (float) Math.max(-1.0, Math.min(1.0, turn * 1.3)) * TerraTerrain.smooth(0.0f, 6.0f, Math.min(k, used - 1 - k));
        }

        Course c = new Course();
        c.x = java.util.Arrays.copyOf(x, used);
        c.z = java.util.Arrays.copyOf(z, used);
        c.half = java.util.Arrays.copyOf(half, used);
        c.bend = java.util.Arrays.copyOf(bend, used);
        c.tunnel = java.util.Arrays.copyOf(tunnel, used);
        int groups = (used - 1 + GROUP - 1) / GROUP;
        c.gx = new double[groups];
        c.gz = new double[groups];
        c.gr = new double[groups];
        c.gmin = new float[groups];
        c.gmax = new float[groups];
        c.minX = c.minZ = Double.MAX_VALUE;
        c.maxX = c.maxZ = -Double.MAX_VALUE;
        for (int g = 0; g < groups; g++) {
            int k0 = g * GROUP, k1 = Math.min(used - 1, k0 + GROUP);
            double sx = 0, sz = 0;
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int k = k0; k <= k1; k++) {
                sx += x[k];
                sz += z[k];
                lo = Math.min(lo, half[k]);
                hi = Math.max(hi, half[k]);
                c.minX = Math.min(c.minX, x[k]);
                c.maxX = Math.max(c.maxX, x[k]);
                c.minZ = Math.min(c.minZ, z[k]);
                c.maxZ = Math.max(c.maxZ, z[k]);
            }
            sx /= k1 - k0 + 1;
            sz /= k1 - k0 + 1;
            double r = 0;
            for (int k = k0; k <= k1; k++) r = Math.max(r, Math.hypot(x[k] - sx, z[k] - sz));
            c.gx[g] = sx;
            c.gz[g] = sz;
            c.gr[g] = r;
            c.gmin[g] = lo;
            c.gmax[g] = hi;
        }
        return c;
    }

    /**
     * Ends a river where it first meets another water of the node it runs to: the river that leaves that node, or a bigger one that arrives there. Without this two
     * rivers that come in side by side could run through each other before the node. Moves the last vertex onto the other river and returns how many are left.
     */
    private int cut(double[] x, double[] z, int used, int i, int j, int ti, int tj, int flow) {
        java.util.ArrayList<Course> others = new java.util.ArrayList<>();
        others.add(course(ti, tj));
        for (int code = 0; code < 9; code++) {
            int oi = ti + code % 3 - 1, oj = tj + code / 3 - 1;
            if (code == 4 || oi == i && oj == j || drain(oi, oj) != 8 - code) continue;
            int other = flow(oi, oj);
            if (other > flow || other == flow && (oj < j || oj == j && oi < i)) others.add(course(oi, oj));
        }
        for (int k = 0; k + 1 < used; k++) {
            double first = 2.0;
            for (Course c : others) {
                if (c == DRY || x[k] < c.minX - 20.0 || x[k] > c.maxX + 20.0 || z[k] < c.minZ - 20.0 || z[k] > c.maxZ + 20.0) continue;
                for (int q = 0; q + 1 < c.x.length; q++) first = Math.min(first, meet(x[k], z[k], x[k + 1], z[k + 1], c.x[q], c.z[q], c.x[q + 1], c.z[q + 1]));
            }
            if (first > 1.0) continue;
            x[k + 1] = x[k] + (x[k + 1] - x[k]) * first;
            z[k + 1] = z[k] + (z[k + 1] - z[k]) * first;
            return k + 2;
        }
        return used;
    }

    /** How far along the first segment it meets the second one (0..1), 2 when it does not. */
    private static double meet(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz) {
        double ux = bx - ax, uz = bz - az, vx = dx - cx, vz = dz - cz, det = ux * vz - uz * vx;
        if (det == 0.0) return 2.0;
        double t = ((cx - ax) * vz - (cz - az) * vx) / det, s = ((cx - ax) * uz - (cz - az) * ux) / det;
        return t >= 0.0 && t <= 1.0 && s >= 0.0 && s <= 1.0 ? t : 2.0;
    }

    // ------------------------------------------------------------------------------------------------------------ columns

    private Tile tile(int tx, int tz) {
        int slot = (tx & TILE_SLOTS - 1) * TILE_SLOTS + (tz & TILE_SLOTS - 1);
        Tile known = this.tiles.getAcquire(slot);
        if (known != null && known.x == tx && known.z == tz) return known;
        double cx = (tx + 0.5) * TILE, cz = (tz + 0.5) * TILE, radius = TILE * 0.7072;
        double far = REACH + BLEND + radius + 40.0; // 40: wider than half of any river
        int ci = Math.floorDiv(tx * TILE, CELL), cj = Math.floorDiv(tz * TILE, CELL);
        java.util.ArrayList<Course> near = new java.util.ArrayList<>();
        double nearest = REACH;
        for (int j = cj - 3; j <= cj + 3; j++) {
            for (int i = ci - 3; i <= ci + 3; i++) {
                Course c = course(i, j);
                if (c == DRY || cx < c.minX - far || cx > c.maxX + far || cz < c.minZ - far || cz > c.maxZ + far) continue;
                near.add(c);
                for (int g = 0; g < c.gx.length; g++) nearest = Math.min(nearest, Math.hypot(cx - c.gx[g], cz - c.gz[g]) + c.gr[g] - c.gmin[g] + radius);
            }
        }
        java.util.ArrayList<Course> found = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> groups = new java.util.ArrayList<>();
        for (Course c : near) {
            for (int g = 0; g < c.gx.length; g++) {
                if (Math.hypot(cx - c.gx[g], cz - c.gz[g]) - c.gr[g] - c.gmax[g] - radius > nearest + BLEND) continue;
                found.add(c);
                groups.add(g);
            }
        }
        known = new Tile(tx, tz, found.toArray(new Course[0]), groups.stream().mapToInt(Integer::intValue).toArray());
        this.tiles.setRelease(slot, known);
        return known;
    }

    private static final class Scratch {
        float[] bank = new float[256], half = new float[256], bend = new float[256], tunnel = new float[256];

        void grow() {
            int n = this.bank.length * 2;
            this.bank = java.util.Arrays.copyOf(this.bank, n);
            this.half = java.util.Arrays.copyOf(this.half, n);
            this.bend = java.util.Arrays.copyOf(this.bend, n);
            this.tunnel = java.util.Arrays.copyOf(this.tunnel, n);
        }
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private Sample compute(int wx, int wz) {
        Tile tile = tile(Math.floorDiv(wx, TILE), Math.floorDiv(wz, TILE));
        if (tile.groups.length == 0) return Sample.NONE;
        Scratch s = SCRATCH.get();
        int n = 0;
        float least = REACH;
        for (int q = 0; q < tile.groups.length; q++) {
            Course c = tile.courses[q];
            int g = tile.groups[q];
            double gx = wx - c.gx[g], gz = wz - c.gz[g];
            double skip = least + BLEND + c.gr[g] + c.gmax[g];
            if (skip < 0.0 || gx * gx + gz * gz > skip * skip) continue;
            int k1 = Math.min(c.x.length - 1, (g + 1) * GROUP);
            for (int k = g * GROUP; k < k1; k++) {
                double ax = c.x[k], az = c.z[k], ux = c.x[k + 1] - ax, uz = c.z[k + 1] - az;
                double px = wx - ax, pz = wz - az;
                double len2 = Math.max(1.0e-9, ux * ux + uz * uz);
                double t = Math.max(0.0, Math.min(1.0, (px * ux + pz * uz) / len2));
                double ox = px - t * ux, oz = pz - t * uz;
                float ft = (float) t;
                float half = c.half[k] + (c.half[k + 1] - c.half[k]) * ft;
                float bank = (float) Math.sqrt(ox * ox + oz * oz) - half;
                if (bank > least + BLEND) continue;
                if (bank < least) least = bank;
                if (n == s.bank.length) s.grow();
                float turn = c.bend[k] + (c.bend[k + 1] - c.bend[k]) * ft;
                double side = (ux * pz - uz * px) / Math.sqrt(len2);
                s.bank[n] = bank;
                s.half[n] = half;
                s.bend[n] = -turn * (float) Math.max(-1.0, Math.min(1.0, side / Math.max(2.0, half * 0.8)));
                s.tunnel[n] = c.tunnel[k] + (c.tunnel[k + 1] - c.tunnel[k]) * ft;
                n++;
            }
        }
        if (least >= REACH) return Sample.NONE;
        float sum = 0.0f, half = 0.0f, bend = 0.0f, tunnel = 0.0f;
        for (int k = 0; k < n; k++) {
            float w = 1.0f - (s.bank[k] - least) / BLEND;
            if (w <= 0.0f) continue;
            w *= w;
            sum += w;
            half += w * s.half[k];
            bend += w * s.bend[k];
            tunnel += w * s.tunnel[k];
        }
        // ragged banks: the water's edge wanders by a block or so
        float ragged = 1.0f - TerraTerrain.smooth(24.0f, 48.0f, least);
        if (ragged > 0.0f) {
            least += ragged * (this.noise.noise2(wx / 9.0f + 61.0f, wz / 9.0f - 23.0f) * 0.9f + this.noise.noise2(wx / 3.7f - 8.0f, wz / 3.7f + 44.0f) * 0.3f);
        }
        return new Sample(least, Math.max(1.0f, half / sum), bend / sum, tunnel / sum);
    }

    // ------------------------------------------------------------------------------------------------------------ for tests

    /** The middle lines of the rivers that start in the cells of a square, as {x0, z0, x1, z1, ...}. */
    java.util.List<double[]> courses(int minX, int minZ, int maxX, int maxZ) {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (int j = Math.floorDiv(minZ, CELL); j <= Math.floorDiv(maxZ, CELL); j++) {
            for (int i = Math.floorDiv(minX, CELL); i <= Math.floorDiv(maxX, CELL); i++) {
                Course c = course(i, j);
                if (c == DRY) continue;
                double[] line = new double[c.x.length * 2];
                for (int k = 0; k < c.x.length; k++) {
                    line[2 * k] = c.x[k];
                    line[2 * k + 1] = c.z[k];
                }
                out.add(line);
            }
        }
        return out;
    }
}
