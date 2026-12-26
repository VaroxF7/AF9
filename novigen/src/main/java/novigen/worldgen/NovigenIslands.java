package novigen.worldgen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;

import novigen.util.NoiseGenerator;

/**
 * The islands of the open sea. Each one is drawn from its own numbers: an {@link Outline} (how the coast runs: arms and a crescent bay, a long body with sand spits, a horseshoe round
 * a lagoon, a sprawl of blobs, a headland with pointed capes, an arc, a group of islets), and one to three kinds of {@link Relief} (jungle hills with rock spires, a table with fluted
 * pale walls, grass terraces behind a cliff, red mesas between dunes, a stepped limestone rim, soft hills) that share its ground. Outline and relief are drawn apart from each other, the
 * climate at the place rules some reliefs out, and every size and place in both is random, so no two islands are alike.
 *
 * <p>Three grids of cells hold great, middle and small islands ({@link #SIZES}); a smaller one gives way to a bigger one, so a column has one island at most. The coast is a map of true
 * distances ({@link Shape}), made once for each island that is asked for, so beaches, cliffs and the shelf keep their widths along any outline. One object per world, a pure function of
 * the seed: real chunks, the biome layer and SeedGen ask the same one. The GPU kernels do not know the islands, so areas they reach are computed on the CPU ({@link #reaches}).
 */
public final class NovigenIslands {

    /** One grid: its cell, the least and the greatest radius, the share of the cells that carry an island where the sea has room, the water kept to any other coast, and how many places are tried. */
    record Size(int cell, float least, float most, float share, float strait, int tries) {}

    static final Size[] SIZES = {new Size(6400, 820.0f, 1250.0f, 0.8f, 230.0f, 40), new Size(3500, 330.0f, 760.0f, 0.9f, 190.0f, 40), new Size(1500, 130.0f, 290.0f, 0.75f, 150.0f, 14), new Size(900, 42.0f, 112.0f, 0.6f, 110.0f, 6)};

    /** No land lies farther from the middle than this many radii. */
    static final float EXTENT = 1.4f;
    /** The sea floor is shaped by the island up to this many blocks past that. */
    static final float SHELF = 230.0f;
    /** Blocks between two points of the map of an island. */
    static final int STEP = 4;

    /** Greater islands have coarser maps, so that none takes longer than about 0.2 seconds; the finest noise of the coast is added block by block anyway. */
    static int step(float radius) {
        return radius > 800.0f ? 8 : radius > 450.0f ? 6 : STEP;
    }

    enum Outline { CRAB, LONG, HORSESHOE, SPRAWL, HEADLAND, CRESCENT, GROUP }

    /** The kinds of ground, and how bold the coast is where they meet it: above 0 mostly cliffs, below 0 mostly beaches. */
    enum Relief {
        SPIRES(-0.22f), TABLE(-0.02f), TERRACES(0.75f), MESAS(-0.35f), STEPPED(0.42f), HILLS(-0.45f);

        final float bold;

        Relief(float bold) {
            this.bold = bold;
        }
    }

    /** What the islands need to know of the world without them. */
    interface Sea {
        /** Blocks from the coast, negative at sea. */
        float coast(int x, int z);

        /** Temperature and rain. */
        double[] climate(int x, int z);

        /** True where another landmass has the ground. */
        boolean taken(int x, int z);
    }

    // ------------------------------------------------------------------ one island

    static final class Site {
        final int x, z;
        final float radius;
        /** Outside this distance from the middle nothing is changed. */
        final float reach;
        final long hash;
        final Outline outline;
        final Relief[] reliefs;
        /** the middle of the ground of each relief, in blocks */
        final float[] reliefX, reliefZ;
        /** 0.3 on the smallest islands to 1.2 on the greatest: widths and heights go with it */
        final float scale;
        /** the height of its tables and mesas, of its terraces and its hills, each around 1; and a shift of the noises */
        final float tall, own;
        private volatile Shape shape;

        Site(int x, int z, float radius, long hash, double temp, double rain) {
            this.x = x;
            this.z = z;
            this.radius = radius;
            this.reach = radius * EXTENT + SHELF;
            this.hash = hash;
            this.scale = Math.max(0.3f, Math.min(1.2f, 0.16f + radius / 420.0f));
            SplittableRandom r = new SplittableRandom(hash);
            this.tall = 0.78f + 0.5f * (float) r.nextDouble();
            this.own = (float) r.nextDouble() * 700.0f;
            Relief first = pick(r, temp, rain, null);
            this.outline = outlineOf(r, first, radius);
            int most = radius > 800.0f ? 4 : radius > 420.0f ? 3 : radius > 190.0f ? 2 : 1;
            int count = 1;
            while (count < most && r.nextDouble() < 0.62) count++;
            this.reliefs = new Relief[count];
            this.reliefX = new float[count];
            this.reliefZ = new float[count];
            double a = r.nextDouble() * Math.PI * 2.0;
            for (int i = 0; i < count; i++) {
                this.reliefs[i] = i == 0 ? first : pick(r, temp, rain, this.reliefs);
                double far = count == 1 ? 0.0 : (0.35 + 0.3 * r.nextDouble()) * radius;
                this.reliefX[i] = x + (float) (Math.cos(a) * far);
                this.reliefZ[i] = z + (float) (Math.sin(a) * far);
                a += Math.PI * 2.0 / count * (0.8 + 0.4 * r.nextDouble());
            }
        }

        private static Relief pick(SplittableRandom r, double temp, double rain, Relief[] had) {
            boolean dry = temp > 0.24 && rain < 0.02, hot = temp > 0.2;
            double[] weight = {hot && !dry ? 3.0 : dry ? 0.7 : 1.5, 1.9, 2.0, dry ? 5.0 : 0.0, 1.8, 1.0};
            if (had != null) {
                for (Relief h : had) if (h != null) weight[h.ordinal()] = 0.0;
            }
            double sum = 0.0;
            for (double w : weight) sum += w;
            double at = r.nextDouble() * sum;
            for (int i = 0; i < weight.length; i++) {
                at -= weight[i];
                if (at < 0.0) return Relief.values()[i];
            }
            return Relief.HILLS;
        }

        /** The outline: more often the one its relief is known for than another. */
        private static Outline outlineOf(SplittableRandom r, Relief relief, float radius) {
            if (r.nextDouble() < 0.52) {
                return switch (relief) {
                    case SPIRES -> Outline.CRAB;
                    case TABLE -> Outline.LONG;
                    case TERRACES -> Outline.HORSESHOE;
                    case MESAS -> Outline.SPRAWL;
                    case STEPPED -> Outline.HEADLAND;
                    case HILLS -> r.nextBoolean() ? Outline.CRESCENT : Outline.GROUP;
                };
            }
            return Outline.values()[r.nextInt(Outline.values().length)];
        }

        float distance(int wx, int wz) {
            float dx = wx - this.x, dz = wz - this.z;
            return (float) Math.sqrt(dx * dx + dz * dz);
        }
    }

    /** The maps are kept small: distances in parts of a block, the sand in parts of 1. */
    static final float FINE = 16.0f, SOFT = 127.0f;

    /** The map of an island: a square of points {@link #step} blocks apart. */
    static final class Shape {
        int size, step;
        float x0, z0;
        /** Blocks from the shore line, negative at sea. */
        short[] shore;
        /** The same without its creases: how deep inland a place lies, for the long slopes. */
        short[] broad;
        /** 0 to 1: sand spits and the shores of sandy bays. */
        byte[] soft;
        /** Blocks from the middle of the nearest stream, or null on an island without one. */
        short[] stream;
        /** The streams, from the spring to the sea: x, z and half the width of each point. */
        List<float[][]> streams = new ArrayList<>();
        /** The tarn a stream comes from (x, z, radius), or null. */
        float[] tarn;
        boolean braided;
    }

    /** What the island is at a column. */
    static final class Ground {
        /** Height over the sea level, negative under water. */
        float height;
        /** Blocks from the shore, negative at sea; streams do not count. */
        float inland;
        /** Blocks from the edge of the nearest stream, negative in it. */
        float river;
        /** The relief that has most of the ground here. */
        Relief relief;
        /** True on rock that stands out of the ground: spires, walls, outcrops, sea stacks. */
        boolean rock;
        /** True on the sand of the shore. */
        boolean beach;
        /** True on top of a mesa and on its walls. */
        boolean mesa;
        /** True on the dunes between mesas. */
        boolean dune;
        /** 0 to 1: how much of a cliff the nearest shore is. */
        float bold;

        boolean land() {
            return this.height >= -0.5f;
        }

        /** In the bed of a stream, up to the shore line. */
        boolean stream() {
            return this.river < 0.0f && this.inland > 0.0f;
        }
    }

    // ------------------------------------------------------------------ where they lie

    private static final Object NONE = new Object();
    /** The maps kept at a time, in points: at most some 70 MB, when far terrain shows dozens of islands at once. */
    private static final int KEPT_POINTS = 10_000_000;

    private final long seed;
    private final Sea sea;
    private final NoiseGenerator n;
    private final float share;
    private final NovigenIslandReliefs reliefs;
    @SuppressWarnings("unchecked")
    private final ConcurrentHashMap<Long, Object>[] sites = new ConcurrentHashMap[] {new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>()};
    private final ArrayDeque<Site> mapped = new ArrayDeque<>();
    private long mappedPoints;

    /** @param share how many of the islands there are, 0 to 1 */
    NovigenIslands(long seed, NoiseGenerator noise, float share, Sea sea) {
        this.seed = seed;
        this.n = noise;
        this.share = share;
        this.reliefs = new NovigenIslandReliefs(noise);
        this.sea = sea;
    }

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    private static float unit(long h) {
        return (h >>> 40) / (float) (1 << 24);
    }

    /** The island of a cell of one grid, or null. It lies whole in its cell with everything it changes. */
    Site site(int size, int i, int j) {
        long key = ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        Object known = this.sites[size].get(key);
        if (known == null) {
            Site s = search(size, i, j, key);
            Object raced = this.sites[size].putIfAbsent(key, known = s == null ? NONE : s);
            if (raced != null) known = raced;
        }
        return known == NONE ? null : (Site) known;
    }

    private Site search(int size, int i, int j, long key) {
        Size kind = SIZES[size];
        long h = mix(this.seed ^ key * 0x9E3779B97F4A7C15L ^ 0x49534C414E44L + size);
        if (unit(h) >= kind.share * this.share) return null;
        // more of the smaller radii than of the great ones
        float drawn = unit(mix(h ^ 0x51L));
        float wanted = kind.least + (kind.most - kind.least) * (float) Math.pow(drawn, 1.25);
        int bx = 0, bz = 0;
        float best = 0.0f;
        for (int t = 0; t < kind.tries && best < wanted; t++) {
            long r = mix(h + t * 0x9E3779B97F4A7C15L);
            float edge = wanted * EXTENT + SHELF + 4.0f, room = kind.cell - 2.0f * edge;
            int x = i * kind.cell + (int) (edge + room * unit(r)), z = j * kind.cell + (int) (edge + room * unit(mix(r)));
            float radius = Math.min(wanted, (openness(x, z, kind.strait) - kind.strait) / EXTENT);
            while (radius >= kind.least && radius > best && !clear(x, z, radius * EXTENT, kind.strait * 0.5f)) radius *= 0.93f;
            if (radius < kind.least || radius <= best || !apart(size, x, z, radius * EXTENT + SHELF)) continue;
            best = radius;
            bx = x;
            bz = z;
        }
        if (best <= 0.0f) return null;
        double[] climate = this.sea.climate(bx, bz);
        return new Site(bx, bz, best, mix(h ^ 0x15AL), climate[0], climate[1]);
    }

    private static final float[] RINGS = {250.0f, 500.0f, 750.0f, 1000.0f, 1300.0f, 1650.0f, 2000.0f};

    /** The distance to the nearest coast that is not one of these islands, or 0 where another landmass has the place. */
    private float openness(int x, int z, float strait) {
        float open = -this.sea.coast(x, z);
        if (open <= strait || this.sea.taken(x, z)) return 0.0f;
        // the distance is a guess of the noise, and other landmasses only tell that they are there: look round in rings
        float inner = 0.0f;
        for (float far : RINGS) {
            if (inner >= open) break;
            int around = Math.max(12, Math.round(far / 32.0f));
            for (int k = 0; k < around; k++) {
                double a = (k + 0.5) * 2.0 * Math.PI / around;
                int px = x + (int) Math.round(Math.cos(a) * far), pz = z + (int) Math.round(Math.sin(a) * far);
                open = Math.min(open, this.sea.taken(px, pz) ? inner : far - this.sea.coast(px, pz));
                if (open <= strait) return 0.0f;
            }
            inner = far;
        }
        return open;
    }

    /** Whether there is water of some width all along the rim of an island: the rings of {@link #openness} can miss a narrow cape. */
    private boolean clear(int x, int z, float rim, float strait) {
        int around = Math.max(24, Math.round(rim / 12.0f));
        for (int k = 0; k < around; k++) {
            double a = k * 2.0 * Math.PI / around;
            int px = x + (int) Math.round(Math.cos(a) * rim), pz = z + (int) Math.round(Math.sin(a) * rim);
            if (this.sea.coast(px, pz) > -strait || this.sea.taken(px, pz)) return false;
        }
        return true;
    }

    /** Whether no bigger island reaches into the surroundings of a new one. */
    private boolean apart(int size, int x, int z, float reach) {
        for (int s = 0; s < size; s++) {
            int cell = SIZES[s].cell, r = (int) reach + 1;
            for (int i = Math.floorDiv(x - r, cell); i <= Math.floorDiv(x + r, cell); i++) {
                for (int j = Math.floorDiv(z - r, cell); j <= Math.floorDiv(z + r, cell); j++) {
                    Site other = site(s, i, j);
                    if (other != null && other.distance(x, z) < other.reach + reach) return false;
                }
            }
        }
        return true;
    }

    /** The island whose surroundings a column lies in, or null. */
    Site at(int wx, int wz) {
        // the last cells a thread asked for: a chunk asks thousands of times for the same
        Last last = LAST.get();
        if (last.owner != this) {
            last.owner = this;
            for (int s = 0; s < SIZES.length; s++) last.known[s] = false;
        }
        for (int s = 0; s < SIZES.length; s++) {
            int i = Math.floorDiv(wx, SIZES[s].cell), j = Math.floorDiv(wz, SIZES[s].cell);
            if (!last.known[s] || last.i[s] != i || last.j[s] != j) {
                last.site[s] = site(s, i, j);
                last.i[s] = i;
                last.j[s] = j;
                last.known[s] = true;
            }
            Site at = last.site[s];
            if (at == null) continue;
            float dx = wx - at.x, dz = wz - at.z;
            if (dx * dx + dz * dz < at.reach * at.reach) return at;
        }
        return null;
    }

    private static final class Last {
        NovigenIslands owner;
        final boolean[] known = new boolean[SIZES.length];
        final int[] i = new int[SIZES.length], j = new int[SIZES.length];
        final Site[] site = new Site[SIZES.length];
    }

    private static final ThreadLocal<Last> LAST = ThreadLocal.withInitial(Last::new);

    /** Whether any column of an area lies in the surroundings of an island (what the GPU kernels cannot compute). */
    boolean reaches(int x0, int z0, int width, int height) {
        int x1 = x0 + width - 1, z1 = z0 + height - 1;
        for (int s = 0; s < SIZES.length; s++) {
            int cell = SIZES[s].cell;
            for (int i = Math.floorDiv(x0, cell); i <= Math.floorDiv(x1, cell); i++) {
                for (int j = Math.floorDiv(z0, cell); j <= Math.floorDiv(z1, cell); j++) {
                    Site at = site(s, i, j);
                    if (at == null) continue;
                    double dx = Math.max(0, Math.max(x0 - at.x, at.x - x1)), dz = Math.max(0, Math.max(z0 - at.z, at.z - z1));
                    if (dx * dx + dz * dz < at.reach * at.reach) return true;
                }
            }
        }
        return false;
    }

    /** All islands whose middle lies in a square around a place. */
    List<Site> within(int wx, int wz, int half) {
        List<Site> out = new ArrayList<>();
        for (int s = 0; s < SIZES.length; s++) {
            int cell = SIZES[s].cell;
            for (int i = Math.floorDiv(wx - half, cell); i <= Math.floorDiv(wx + half, cell); i++) {
                for (int j = Math.floorDiv(wz - half, cell); j <= Math.floorDiv(wz + half, cell); j++) {
                    Site at = site(s, i, j);
                    if (at != null && Math.abs(at.x - wx) <= half && Math.abs(at.z - wz) <= half) out.add(at);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the map of an island

    Shape shape(Site s) {
        Shape known = s.shape;
        if (known != null) return known;
        synchronized (s) {
            if (s.shape != null) return s.shape;
            known = NovigenIslandShapes.draw(s, this.n);
            s.shape = known;
        }
        synchronized (this.mapped) {
            this.mapped.add(s);
            this.mappedPoints += (long) known.size * known.size;
            while (this.mappedPoints > KEPT_POINTS && this.mapped.size() > 4) {
                Site old = this.mapped.poll();
                Shape gone = old.shape;
                if (gone != null) this.mappedPoints -= (long) gone.size * gone.size;
                old.shape = null;
            }
        }
        return known;
    }

    // ------------------------------------------------------------------ the ground

    private static final class Memo {
        Site site;
        int x, z;
        final Ground ground = new Ground();
        final NovigenIslandReliefs.Place place = new NovigenIslandReliefs.Place();
    }

    private static final ThreadLocal<Memo> GROUND = ThreadLocal.withInitial(Memo::new);

    /** The island at a column. The answer is one object per thread: read it before asking again. */
    Ground ground(Site s, int wx, int wz) {
        Memo m = GROUND.get();
        if (m.site == s && m.x == wx && m.z == wz) return m.ground;
        m.site = null;
        compute(s, wx, wz, m.ground, m.place);
        m.site = s;
        m.x = wx;
        m.z = wz;
        return m.ground;
    }

    /**
     * The ground height of a column near an island.
     *
     * @param natural the height of the ordinary sea floor there
     */
    float height(Site s, int wx, int wz, float natural, int seaLevel) {
        Ground g = ground(s, wx, wz);
        if (g.inland > 0.0f || g.height > 0.0f) return seaLevel + g.height;
        // the higher of the two floors, rounded where they meet; an islet of the ordinary sea stands only at some distance
        float floor = -NovigenTerrain.smin(-natural, -(seaLevel + g.height), 9.0f);
        return Math.min(floor, seaLevel - 0.6f + Math.max(0.0f, -g.inland - 60.0f) * 0.9f);
    }

    private float noise(float x, float z) {
        return this.n.noise2(x, z);
    }

    /** A noise from 0 to 1. */
    private float unit(float x, float z) {
        return Math.max(0.0f, Math.min(1.0f, this.n.noise2(x, z) * 0.6f + 0.5f));
    }

    private static float bilinear(short[] f, int size, float gx, float gz) {
        int i = Math.max(0, Math.min(size - 2, (int) gx)), j = Math.max(0, Math.min(size - 2, (int) gz));
        float u = Math.max(0.0f, Math.min(1.0f, gx - i)), v = Math.max(0.0f, Math.min(1.0f, gz - j));
        int at = j * size + i;
        return ((f[at] + (f[at + 1] - f[at]) * u) * (1.0f - v) + (f[at + size] + (f[at + size + 1] - f[at + size]) * u) * v) / FINE;
    }

    private static float bilinear(byte[] f, int size, float gx, float gz) {
        int i = Math.max(0, Math.min(size - 2, (int) gx)), j = Math.max(0, Math.min(size - 2, (int) gz));
        float u = Math.max(0.0f, Math.min(1.0f, gx - i)), v = Math.max(0.0f, Math.min(1.0f, gz - j));
        int at = j * size + i;
        return ((f[at] + (f[at + 1] - f[at]) * u) * (1.0f - v) + (f[at + size] + (f[at + size + 1] - f[at + size]) * u) * v) / SOFT;
    }

    private void compute(Site s, int wx, int wz, Ground g, NovigenIslandReliefs.Place p) {
        Shape m = shape(s);
        float[] w = p.weight;
        float gx = (wx - m.x0) / m.step, gz = (wz - m.z0) / m.step;
        float soft = bilinear(m.soft, m.size, gx, gz);
        float d = bilinear(m.shore, m.size, gx, gz)
                + (noise(wx / 21.0f + 13.0f, wz / 21.0f - 7.0f) * 2.6f + noise(wx / 8.3f - 31.0f, wz / 8.3f + 3.0f) * 1.2f) * (1.0f - 0.7f * soft) * Math.min(1.0f, 0.35f + s.scale);
        g.inland = d;
        g.rock = false;
        g.beach = false;
        g.dune = false;
        g.mesa = false;
        g.river = Float.MAX_VALUE;
        // whose ground it is
        int count = s.reliefs.length;
        w[0] = 1.0f;
        if (count > 1) {
            float wave = 0.16f * s.radius, band = 14.0f + 16.0f * s.scale, sum = 0.0f;
            float fx = wx + noise(wx / 170.0f + s.own, wz / 170.0f) * wave + noise(wx / 47.0f, wz / 47.0f - s.own) * 13.0f;
            float fz = wz + noise(wx / 170.0f - s.own, wz / 170.0f + 91.0f) * wave + noise(wx / 47.0f + 57.0f, wz / 47.0f + s.own) * 13.0f;
            for (int i = 0; i < count; i++) {
                float own = dist(fx - s.reliefX[i], fz - s.reliefZ[i]), other = Float.MAX_VALUE;
                for (int k = 0; k < count; k++) if (k != i) other = Math.min(other, dist(fx - s.reliefX[k], fz - s.reliefZ[k]));
                w[i] = smooth(-band, band, (other - own) * 0.5f);
                sum += w[i];
            }
            for (int i = 0; i < count; i++) w[i] /= Math.max(1.0e-4f, sum);
        }
        int most = 0;
        float bold = 0.0f;
        for (int i = 0; i < count; i++) {
            if (w[i] > w[most]) most = i;
            bold += w[i] * s.reliefs[i].bold;
        }
        g.relief = s.reliefs[most];
        // cliffs and beaches take turns along the coast; bays and spits are sand
        bold = smooth(-0.16f, 0.16f, bold + 0.85f * noise(wx / (150.0f * s.scale + 40.0f) + s.own, wz / (150.0f * s.scale + 40.0f) - 23.0f)) * (1.0f - smooth(0.05f, 0.45f, soft));
        g.bold = bold;
        if (m.stream != null) g.river = stream(m, wx, wz, bilinear(m.stream, m.size, gx, gz), p);
        if (d <= 0.0f) {
            sea(s, wx, wz, g);
            return;
        }
        float broad = Math.max(0.0f, bilinear(m.broad, m.size, gx, gz));
        // the shore: sand that rises in a long face to a low berm; none under a cliff
        float beach = lerp((13.0f + 20.0f * unit(wx / 130.0f + 7.0f, wz / 130.0f + s.own)) * Math.min(1.0f, 0.3f + s.scale * 0.8f) * (1.0f + 0.5f * soft), 1.2f, smooth(0.25f, 0.75f, bold));
        float strand = 0.35f + 2.7f * (float) Math.pow(Math.min(1.0f, d / beach), 1.25) + 0.3f * smooth(beach, beach + 30.0f, d);
        p.x = wx;
        p.z = wz;
        p.shore = d;
        p.broad = broad;
        p.beach = beach;
        p.strand = strand;
        p.bold = bold;
        p.soft = soft;
        p.mesa = false;
        float h = 0.0f, stone = 0.0f, sand = 0.0f;
        for (int i = 0; i < count; i++) {
            if (w[i] < 0.004f) continue;
            p.stone = 0.0f;
            float own = this.reliefs.height(s.reliefs[i], s, p);
            h += w[i] * own;
            stone += w[i] * p.stone;
            if (s.reliefs[i] == Relief.MESAS) sand += w[i];
        }
        h = Math.max(0.3f, h);
        // a stream wears its valley down to the sea level: wide between hills and dunes, a gorge in a table
        if (g.river < 400.0f) {
            if (g.river < 0.0f) {
                g.height = -NovigenTerrain.bedDepth(m.braided ? 1.9f : 2.0f + 3.0f * s.scale, g.river, Math.max(2.0f, p.half), 0.0f);
                return;
            }
            boolean gorge = g.relief == Relief.TABLE || g.relief == Relief.TERRACES || g.relief == Relief.STEPPED;
            // the valley is wide here and narrow there
            float off = g.river * (1.0f + 0.45f * noise(wx / 83.0f + 9.0f, wz / 83.0f - s.own) + 0.2f * noise(wx / 27.0f, wz / 27.0f + 61.0f));
            float rise = 0.45f + off * (gorge ? 0.24f : 0.07f) + off * off * (gorge ? 0.03f : 0.0045f);
            float cut = NovigenTerrain.smin(h, rise, 3.0f);
            if (h - cut > 5.0f && !gorge) stone = 0.0f;
            h = Math.max(0.3f, cut);
        }
        g.height = h;
        g.rock = stone > 0.5f;
        float ragged = noise(wx / 13.0f + 5.0f, wz / 13.0f + 71.0f) * 0.25f + noise(wx / 5.0f, wz / 5.0f) * 0.12f;
        g.beach = !g.rock && d < beach * (0.92f + ragged) && h < 4.6f;
        g.mesa = p.mesa && sand > 0.5f;
        // dunes between the mesas, with pockets of scrub
        g.dune = !g.rock && !g.beach && !p.mesa && sand > 0.5f + ragged * 0.6f && noise(wx / 88.0f - 61.0f, wz / 88.0f + 19.0f) + 0.5f * noise(wx / 23.0f, wz / 23.0f - 37.0f) < 0.42f;
    }

    /** Blocks from the edge of the nearest stream, negative in it. {@code coarse}: the distance to its middle on the map of the island. */
    private float stream(Shape m, int wx, int wz, float coarse, NovigenIslandReliefs.Place p) {
        if (coarse > 60.0f) return coarse - 8.0f;
        float best = Float.MAX_VALUE;
        for (float[][] stream : m.streams) {
            float along = 0.0f;
            for (int i = 0; i + 1 < stream.length; i++) {
                float[] a = stream[i], b = stream[i + 1];
                float dx = b[0] - a[0], dz = b[1] - a[1], length = dist(dx, dz);
                float t = Math.max(0.0f, Math.min(1.0f, ((wx - a[0]) * dx + (wz - a[1]) * dz) / Math.max(1.0f, length * length)));
                float off = dist(wx - a[0] - dx * t, wz - a[1] - dz * t), half = lerp(a[2], b[2], t);
                if (off - half < best + 18.0f) {
                    float edge = off - half;
                    if (m.braided) {
                        // it parts round banks of sand and joins again
                        float at = along + length * t, side = (wx - a[0]) * dz - (wz - a[1]) * dx > 0.0f ? off : -off;
                        float apart = 15.0f * smooth(-0.1f, 0.5f, noise(at / 66.0f + m.x0, 3.0f)), lean = 9.0f * noise(at / 41.0f, m.z0);
                        edge = Math.min(Math.abs(side - apart - lean), Math.abs(side + apart - lean)) - half * (apart > 6.0f ? 0.72f : 1.0f);
                        if (apart > 11.0f) edge = Math.min(edge, Math.abs(side - lean + 4.0f * noise(at / 19.0f, 9.0f)) - half * 0.45f);
                    }
                    if (edge < best) {
                        best = edge;
                        p.half = half;
                    }
                }
                along += length;
            }
        }
        if (m.tarn != null) {
            float edge = dist(wx - m.tarn[0], wz - m.tarn[1]) - m.tarn[2] * (1.0f + 0.3f * noise(wx / 31.0f, wz / 31.0f + 5.0f));
            if (edge < best) {
                best = edge;
                p.half = m.tarn[2];
            }
        }
        return best + noise(wx / 12.0f + 71.0f, wz / 12.0f - 19.0f) * 1.2f;
    }

    /** The sea round an island: long shoals off the sand, deep water under the cliffs with stacks of rock in it. */
    private void sea(Site s, int wx, int wz, Ground g) {
        float out = -g.inland;
        float flat = 0.55f + 0.05f * Math.min(out, 60.0f) + 0.17f * Math.max(0.0f, Math.min(out, 105.0f) - 60.0f);
        float steep = 2.2f + 0.19f * Math.min(out, 105.0f);
        float fall = lerp(flat, steep, g.bold) + 0.72f * Math.max(0.0f, out - 105.0f) + noise(wx / 39.0f + 29.0f, wz / 39.0f - 3.0f) * 1.2f * smooth(6.0f, 40.0f, out);
        // bars of sand just under the water
        float bar = smooth(0.30f, 0.62f, noise(wx / 58.0f + s.own, wz / 34.0f + 11.0f)) * smooth(5.0f, 16.0f, out) * (1.0f - smooth(45.0f, 85.0f, out)) * (1.0f - g.bold);
        fall = lerp(fall, 0.75f, 0.85f * bar);
        // the bed of a stream runs out into the shallows
        if (g.river < 0.0f) fall = Math.max(fall, lerp(1.6f, 0.0f, smooth(10.0f, 50.0f, out)));
        g.height = -Math.max(0.55f, fall);
        if (g.bold > 0.25f && out > 5.0f && out < 75.0f) {
            float stack = this.reliefs.stack(s, wx, wz) * smooth(0.25f, 0.6f, g.bold) * (1.0f - smooth(45.0f, 75.0f, out));
            if (stack > 0.0f) {
                float top = -Math.max(0.55f, fall) + stack;
                if (top > 0.6f || top < -1.0f) g.height = Math.max(g.height, top);
                g.rock = top > 0.0f;
            }
        }
    }

    private static float dist(float x, float z) {
        return (float) Math.sqrt(x * x + z * z);
    }

    private static float smooth(float edge0, float edge1, float v) {
        return NovigenTerrain.smooth(edge0, edge1, v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
