package novigen.worldgen;

import java.util.concurrent.ConcurrentHashMap;

import novigen.util.NoiseGenerator;

/**
 * The Arctic: a rare, very big landmass under an ice cap, cut by deep fjords, standing in an ice-cold sea. There is at most one in each cell of
 * {@link #CELL} blocks, at the coldest place of the cell, and only where that is among the coldest of the world. Its shape is one of the maps of
 * {@link NovigenArcticMap} (the landmasses of Sprez's Realistic Terrain Generator, credits in {@code docs/novigen-arctic-credits.md}), at four fifths of
 * their size, turned or mirrored one of eight ways.
 *
 * <p>Around a landmass everything gives way smoothly: the climate falls to deep frost (so the seas run through the Breakaway Ocean into Arctic
 * Serene), and the ordinary land sinks away until only open sea is left where the landmass stands.
 *
 * <p>One object per world, a pure function of the seed: real chunks, the biome layer and SeedGen ask the same one. The GPU kernels do not know the
 * Arctic, so the areas it reaches are computed on the CPU ({@link #reaches}).
 */
public final class NovigenArctic {

    /** Size of the map in the world: blocks per grid point (8 blocks in the original, at four fifths of its size). */
    static final float SCALE = 0.8f;
    /**
     * The land is low: round snow domes of 40 to 90 blocks over open bays, as in the reference picture (docs/pr-images/arctic-reference.jpg), not the
     * mountains of up to 420 blocks the map holds. Heights rise at {@link #RISE} of the map's at the shore and level off toward {@link #CEILING}.
     */
    private static final float RISE = 0.46f, CEILING = 128.0f;
    /** Glaciers end in a wall of about this many blocks, never in a thin skin of ice. */
    private static final float ICE_EDGE = 3.6f;
    static final float STEP = 8.0f * SCALE;
    /** The fjords and the sea around the coast are cut deeper than in the original: blocks of depth per block. */
    static final float DEPTH_SCALE = 1.55f;

    /** One landmass per cell of this many blocks at most. */
    static final int CELL = 20480;
    /** The coldest place of a cell must be at least this cold for a landmass. */
    static final double COLD_ENOUGH = -0.53;
    /** No landmass within this many blocks of another, nor of the world's origin. */
    static final int APART = 13000, FROM_ORIGIN = 8000;
    /** Every landmass ends inside this radius: the ordinary land is gone from here on inward. */
    static final float LAND_RADIUS = 3750.0f;
    /** Outside this radius nothing is changed. */
    static final float REACH = 5700.0f;
    /** The climate temperature at the heart of the Arctic. */
    private static final double FROST = -0.66;

    /** The climate temperature (-1..1) without the Arctic. */
    @FunctionalInterface
    interface Climate {
        double temperature(int x, int z);
    }

    /** One landmass: its centre, its map and how that is turned. */
    record Site(int x, int z, int map, int turn, double cold) {
        double distance(int wx, int wz) {
            return Math.hypot((double) wx - x, (double) wz - z);
        }
    }

    private static final Site NONE = new Site(0, 0, -1, 0, 0.0);

    private final long seed;
    private final Climate climate;
    private final NoiseGenerator noise;
    private final ConcurrentHashMap<Long, Site> candidates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Site> sites = new ConcurrentHashMap<>();

    NovigenArctic(long seed, NoiseGenerator noise, Climate climate) {
        this.seed = seed;
        this.noise = noise;
        this.climate = climate;
    }

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
    }

    /** The coldest place of a cell, or {@link #NONE} when it is not cold enough. */
    private Site candidate(int i, int j) {
        long key = key(i, j);
        Site known = this.candidates.get(key);
        if (known != null) return known;
        final int n = 12, step = CELL / n;
        double cold = Double.MAX_VALUE;
        int bx = 0, bz = 0;
        for (int a = 0; a < n; a++) {
            for (int b = 0; b < n; b++) {
                int x = i * CELL + a * step + step / 2, z = j * CELL + b * step + step / 2;
                double t = this.climate.temperature(x, z);
                if (t < cold) {
                    cold = t;
                    bx = x;
                    bz = z;
                }
            }
        }
        Site found = NONE;
        if (cold < COLD_ENOUGH + 0.06) {
            // look around the coldest grid point once more, so the landmass stands in the middle of the cold
            for (int s = step / 3; s >= step / 27; s /= 3) {
                int cx = bx, cz = bz;
                for (int a = -1; a <= 1; a++) {
                    for (int b = -1; b <= 1; b++) {
                        double t = this.climate.temperature(cx + a * s, cz + b * s);
                        if (t < cold) {
                            cold = t;
                            bx = cx + a * s;
                            bz = cz + b * s;
                        }
                    }
                }
            }
            if (cold < COLD_ENOUGH && Math.hypot(bx, bz) >= FROM_ORIGIN) {
                long h = mix(this.seed ^ key * 0x9E3779B97F4A7C15L);
                found = new Site(bx, bz, (int) ((h >>> 8 & 0xFFFF) % NovigenArcticMap.COUNT), (int) (h >>> 40 & 7), cold);
            }
        }
        this.candidates.put(key, found);
        return found;
    }

    /** The landmass of a cell, or null: a candidate stands back where a colder one is too near. */
    private Site site(int i, int j) {
        long key = key(i, j);
        Site known = this.sites.get(key);
        if (known == null) {
            known = candidate(i, j);
            for (int a = -1; a <= 1 && known != NONE; a++) {
                for (int b = -1; b <= 1; b++) {
                    if (a == 0 && b == 0) continue;
                    Site other = candidate(i + a, j + b);
                    if (other != NONE && other.distance(known.x, known.z) < APART && (other.cold < known.cold || other.cold == known.cold && (a < 0 || a == 0 && b < 0))) {
                        known = NONE;
                        break;
                    }
                }
            }
            this.sites.put(key, known);
        }
        return known == NONE ? null : known;
    }

    /** The centre of the landmass nearest to a place among the cells up to {@code cells} away, or null. */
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

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    /** The cells around the last place a thread asked for: the four whose landmass can reach a quarter of a cell. */
    private static final class Near {
        NovigenArctic owner;
        int qx, qz;
        boolean any;
        final Site[] sites = new Site[4];
    }

    private static final ThreadLocal<Near> NEAR = ThreadLocal.withInitial(Near::new);

    /** The landmass whose surroundings a column lies in (within {@link #REACH} of its centre), or null. */
    Site at(int wx, int wz) {
        Near near = NEAR.get();
        int qx = Math.floorDiv(wx, CELL / 2), qz = Math.floorDiv(wz, CELL / 2);
        if (near.owner != this || near.qx != qx || near.qz != qz) {
            // in the first half of a cell the one before it can reach here, in the second half the one after it
            int i = Math.floorDiv(qx, 2), j = Math.floorDiv(qz, 2);
            int oi = (qx & 1) == 0 ? i - 1 : i + 1, oj = (qz & 1) == 0 ? j - 1 : j + 1;
            near.sites[0] = site(i, j);
            near.sites[1] = site(oi, j);
            near.sites[2] = site(i, oj);
            near.sites[3] = site(oi, oj);
            near.any = near.sites[0] != null || near.sites[1] != null || near.sites[2] != null || near.sites[3] != null;
            near.owner = this;
            near.qx = qx;
            near.qz = qz;
        }
        if (!near.any) return null;
        for (Site s : near.sites) {
            if (s == null) continue;
            float dx = wx - s.x, dz = wz - s.z;
            if (dx * dx + dz * dz < REACH * REACH) return s;
        }
        return null;
    }

    /** Whether any column of an area lies in the surroundings of a landmass (what the GPU kernels cannot compute). */
    boolean reaches(int x0, int z0, int width, int height) {
        int step = CELL / 2;
        for (int z = z0; ; z = Math.min(z + step, z0 + height - 1)) {
            for (int x = x0; ; x = Math.min(x + step, x0 + width - 1)) {
                at(x, z);
                for (Site s : NEAR.get().sites) {
                    if (s == null) continue;
                    double dx = Math.max(0, Math.max(x0 - s.x, s.x - (x0 + width - 1)));
                    double dz = Math.max(0, Math.max(z0 - s.z, s.z - (z0 + height - 1)));
                    if (dx * dx + dz * dz < REACH * REACH) return true;
                }
                if (x == x0 + width - 1) break;
            }
            if (z == z0 + height - 1) return false;
        }
    }

    /** The climate temperature with the Arctic's frost: falls to {@link #FROST} toward the landmass. */
    double cool(int wx, int wz, double temp) {
        Site s = at(wx, wz);
        if (s == null || temp <= FROST) return temp;
        double k = 1.0 - NovigenTerrain.smooth(LAND_RADIUS - 500.0f, REACH - 550.0f, outward(this.noise, s, wx, wz));
        return temp + (FROST - temp) * k;
    }

    /** The distance from the centre of a landmass, wavy by up to about 500 blocks, so nothing around it ends on a circle. */
    private static float outward(NoiseGenerator n, Site s, int wx, int wz) {
        return (float) s.distance(wx, wz) + n.noise2(wx / 1700.0f - 61.0f, wz / 1700.0f + 23.0f) * 360.0f + n.noise2(wx / 480.0f + 19.0f, wz / 480.0f - 47.0f) * 120.0f;
    }

    /** The coast distance of the ordinary land around a landmass: the land sinks away toward it, from its shores inward, until only sea is left. */
    static float retreat(NoiseGenerator n, Site s, int wx, int wz, float coast) {
        if (s == null) return coast;
        float k = 1.0f - NovigenTerrain.smooth(LAND_RADIUS, REACH - 550.0f, outward(n, s, wx, wz));
        return k <= 0.0f ? coast : coast - k * (Math.max(coast, 0.0f) + 640.0f);
    }

    // ------------------------------------------------------------------ the ground

    /** What the map holds at a place: the ground's height over the sea level (blocks, with the ice), the ice on it, and how steep the map is there. */
    static final class Ground {
        /** Height over the sea level, negative under water. */
        float height;
        /** Thickness of the ice in blocks, 0 where there is none. */
        float ice;
        /** Rise over run of the broad ground (without the fine relief). */
        float slope;
        /** Ground in front of a glacier that its ice has only just left. */
        boolean bare;

        boolean land() {
            return this.height >= -0.5f;
        }
    }

    private static final ThreadLocal<float[]> WEIGHTS = ThreadLocal.withInitial(() -> new float[16]);

    /** Reads the map for a column. */
    Ground ground(Site s, int wx, int wz, Ground out) {
        // the coast and the ice fronts wander a little inside the grid of the map
        float px = wx - s.x + this.noise.noise2(wx / 27.0f + 31.0f, wz / 27.0f - 7.0f) * 3.4f + this.noise.noise2(wx / 9.0f - 5.0f, wz / 9.0f + 61.0f) * 1.2f;
        float pz = wz - s.z + this.noise.noise2(wx / 27.0f - 89.0f, wz / 27.0f + 13.0f) * 3.4f + this.noise.noise2(wx / 9.0f + 45.0f, wz / 9.0f - 27.0f) * 1.2f;
        float a = (s.turn & 1) != 0 ? pz : px, b = (s.turn & 1) != 0 ? px : pz;
        if ((s.turn & 2) != 0) a = -a;
        if ((s.turn & 4) != 0) b = -b;
        float u = a / STEP + (NovigenArcticMap.SIZE - 1) * 0.5f, v = b / STEP + (NovigenArcticMap.SIZE - 1) * 0.5f;
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        float fu = u - iu, fv = v - iv;
        NovigenArcticMap map = NovigenArcticMap.get(s.map);
        float[] w = WEIGHTS.get();
        cubic(fu, w, 0);
        cubic(fv, w, 8);
        float h = 0.0f, hu = 0.0f, hv = 0.0f;
        for (int j = 0; j < 4; j++) {
            float row = 0.0f, rowSlope = 0.0f;
            for (int i = 0; i < 4; i++) {
                float g = map.height(iu - 1 + i, iv - 1 + j);
                row += g * w[i];
                rowSlope += g * w[4 + i];
            }
            h += row * w[8 + j];
            hu += rowSlope * w[8 + j];
            hv += row * w[12 + j];
        }
        float ice = (map.ice(iu, iv) * (1.0f - fu) + map.ice(iu + 1, iv) * fu) * (1.0f - fv)
                + (map.ice(iu, iv + 1) * (1.0f - fu) + map.ice(iu + 1, iv + 1) * fu) * fv;
        // the map is asked for the coast and its slopes only: deeper down its ground falls away, so the sea floor there is the ordinary one of the ocean
        if (h < -26.0f) h -= 2.6f * (-26.0f - h);
        float rim = Math.max(Math.abs(a), Math.abs(b)) / STEP - NovigenArcticMap.SIZE * 0.46f;
        if (h < 0.0f && rim > 0.0f) h -= rim * 2.0f * Math.min(1.0f, h * -0.02f); // and off the rim of the map, but not as a wall at the shore
        float bed = h - ice;
        out.height = low(h);
        out.slope = (float) Math.sqrt(hu * hu + hv * hv) / STEP * (h > 0.0f ? RISE * (1.0f - out.height / CEILING) : DEPTH_SCALE);
        out.ice = ice < 0.3f ? 0.0f : out.height - low(bed);
        out.bare = false;
        if (out.ice > 0.0f && h > 0.0f) {
            if (out.ice < ICE_EDGE) { // the glacier has ended: bare ground at the foot of its wall
                out.height = Math.max(out.height - out.ice, Math.min(out.height, 1.0f));
                out.ice = 0.0f;
                out.bare = true;
            } else if (out.slope > 0.85f) { // too steep to hold ice: rock stands there
                out.ice = 0.0f;
            }
        }
        relief(wx, wz, out);
        islands(s, wx, wz, out);
        return out;
    }

    /** The height of a place of the map over the sea level in the world. */
    private static float low(float h) {
        return h > 0.0f ? CEILING * (1.0f - (float) Math.exp(-h * RISE / CEILING)) : h * DEPTH_SCALE;
    }

    // ------------------------------------------------------------------ islands in the bays

    /** One island: a round, snow-capped dome of rock with steep flanks. */
    private record Island(float x, float z, float radius, float height, float turn, float stretch) {}

    private static final int ISLAND_CELL = 640, ISLAND_CELLS = 12;
    private static final Island[] NO_ISLANDS = new Island[0];
    private final ConcurrentHashMap<Site, Island[]> islands = new ConcurrentHashMap<>();

    private static float unit(long h, int part) {
        return (mix(h + part * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24);
    }

    /** The islands around a landmass: only where the map has open, deep water around them, so they close no fjord. */
    private Island[] islandsOf(Site s) {
        Island[] known = this.islands.get(s);
        if (known != null) return known;
        Island[] found = new Island[ISLAND_CELLS * ISLAND_CELLS];
        int count = 0;
        for (int i = 0; i < ISLAND_CELLS; i++) {
            for (int j = 0; j < ISLAND_CELLS; j++) {
                long h = mix(this.seed ^ key(s.x, s.z) * 31L ^ (i * 73L + j) * 0xC2B2AE3D27D4EB4FL);
                if (unit(h, 1) > 0.80f) continue;
                float x = (i - ISLAND_CELLS / 2 + 0.25f + 0.5f * unit(h, 2)) * ISLAND_CELL, z = (j - ISLAND_CELLS / 2 + 0.25f + 0.5f * unit(h, 3)) * ISLAND_CELL;
                float u = unit(h, 4);
                float radius = 60.0f + 155.0f * u;
                if (Math.hypot(x, z) + radius * 1.6f > LAND_RADIUS - 500.0f) continue;
                boolean open = true;
                for (int k = 0; k < 12 && open; k++) {
                    double a = k * Math.PI / 6.0;
                    open = mapHeight(s, x + (float) Math.cos(a) * radius * 1.45f, z + (float) Math.sin(a) * radius * 1.45f) < -4.0f;
                }
                if (!open || mapHeight(s, x, z) >= -4.0f) continue;
                found[count++] = new Island(x, z, radius, (0.27f + 0.12f * unit(h, 5)) * radius + 16.0f, unit(h, 6) * (float) Math.PI, 1.0f + 0.5f * unit(h, 7));
            }
        }
        known = count == 0 ? NO_ISLANDS : java.util.Arrays.copyOf(found, count);
        this.islands.put(s, known);
        return known;
    }

    /** The nearest grid point of the map to a place given from the centre of the landmass. */
    private static float mapHeight(Site s, float px, float pz) {
        float a = (s.turn & 1) != 0 ? pz : px, b = (s.turn & 1) != 0 ? px : pz;
        if ((s.turn & 2) != 0) a = -a;
        if ((s.turn & 4) != 0) b = -b;
        return NovigenArcticMap.get(s.map).height(Math.round(a / STEP + (NovigenArcticMap.SIZE - 1) * 0.5f), Math.round(b / STEP + (NovigenArcticMap.SIZE - 1) * 0.5f));
    }

    private void islands(Site s, int wx, int wz, Ground g) {
        if (g.height >= 0.0f) return;
        float px = wx - s.x, pz = wz - s.z;
        for (Island o : islandsOf(s)) {
            float dx = px - o.x, dz = pz - o.z;
            float reach = o.radius * o.stretch * 1.6f + 190.0f; // from here on its flank lies deeper than any sea floor
            if (dx * dx + dz * dz > reach * reach) continue;
            float cos = (float) Math.cos(o.turn), sin = (float) Math.sin(o.turn);
            float along = (dx * cos + dz * sin) / (o.radius * o.stretch), across = (-dx * sin + dz * cos) / o.radius * (0.85f + 0.15f * o.stretch);
            float q = (float) Math.sqrt(along * along + across * across)
                    * (1.0f + 0.20f * this.noise.noise2(wx / 95.0f + 17.0f, wz / 95.0f - 71.0f) + 0.08f * this.noise.noise2(wx / 23.0f - 3.0f, wz / 23.0f + 31.0f));
            // a dome with one flank steeper than the other, and the slope going on under water
            float power = 2.3f + 0.9f * this.noise.noise2(o.x / 50.0f, o.z / 50.0f);
            float height = o.height * (1.0f + 0.26f * this.noise.noise2(wx / 105.0f - 211.0f, wz / 105.0f + 87.0f)); // two or three humps
            float top = q < 1.0f ? height * (1.0f - (float) Math.pow(q, power)) : (1.0f - q) * o.radius * 1.35f;
            if (top <= g.height) continue;
            g.height = top;
            g.ice = 0.0f;
            g.bare = false;
            g.slope = q < 1.0f ? o.height / o.radius * power * (float) Math.pow(q, power - 1.0f) : 1.1f;
            relief(wx, wz, g);
        }
    }

    /** Catmull-Rom weights at {@code at}, their derivatives behind them. */
    private static void cubic(float t, float[] w, int at) {
        float t2 = t * t, t3 = t2 * t;
        w[at] = 0.5f * (-t3 + 2.0f * t2 - t);
        w[at + 1] = 0.5f * (3.0f * t3 - 5.0f * t2 + 2.0f);
        w[at + 2] = 0.5f * (-3.0f * t3 + 4.0f * t2 + t);
        w[at + 3] = 0.5f * (t3 - t2);
        w[at + 4] = 0.5f * (-3.0f * t2 + 4.0f * t - 1.0f);
        w[at + 5] = 0.5f * (9.0f * t2 - 10.0f * t);
        w[at + 6] = 0.5f * (-9.0f * t2 + 8.0f * t + 1.0f);
        w[at + 7] = 0.5f * (3.0f * t2 - 2.0f * t);
    }

    /**
     * The fine relief the grid of the map is too coarse for: ribs and gullies on the rock walls, frost-heaved hummocks on the tundra, soft drifts on the ice
     * cap, and crevasses where a glacier runs steeply to the sea.
     */
    private void relief(int wx, int wz, Ground g) {
        float shore = NovigenTerrain.smooth(1.0f, 7.0f, g.height);
        if (g.height < -1.0f) {
            // rock steps under water
            g.height += this.noise.noise2(wx / 19.0f + 5.0f, wz / 19.0f - 33.0f) * 2.4f * NovigenTerrain.smooth(-1.0f, -9.0f, g.height) * NovigenTerrain.smooth(0.5f, 1.2f, g.slope);
            return;
        }
        if (shore <= 0.0f) return;
        if (g.ice <= 0.0f) {
            float wall = NovigenTerrain.smooth(0.55f, 1.2f, g.slope);
            float rib = 1.0f - Math.abs(this.noise.noise2(wx / 24.0f + 71.0f, wz / 24.0f + 9.0f));
            float fine = this.noise.noise2(wx / 8.5f - 13.0f, wz / 8.5f + 27.0f);
            float hummock = this.noise.noise2(wx / 13.0f + 3.0f, wz / 13.0f - 51.0f) * 0.5f + this.noise.noise2(wx / 41.0f - 17.0f, wz / 41.0f + 5.0f) * 1.4f;
            g.height += shore * (wall * ((rib * rib - 0.45f) * 4.0f + fine * 1.2f) + (1.0f - wall) * hummock);
        } else {
            float drift = this.noise.noise2(wx / 64.0f - 9.0f, wz / 64.0f + 77.0f) * 1.1f + this.noise.noise2(wx / 21.0f + 15.0f, wz / 21.0f - 3.0f) * 0.25f;
            g.height += shore * drift;
            // crevasses: a few thin, winding ones where a glacier runs down to the sea
            float steep = NovigenTerrain.smooth(0.22f, 0.42f, g.slope) * NovigenTerrain.smooth(6.0f, 10.0f, g.ice) * (1.0f - NovigenTerrain.smooth(45.0f, 65.0f, g.height));
            if (steep > 0.0f) {
                float swarm = NovigenTerrain.smooth(0.25f, 0.45f, this.noise.noise2(wx / 95.0f + 203.0f, wz / 95.0f - 19.0f));
                float line = Math.abs(this.noise.noise2(wx / 26.0f + 401.0f, wz / 26.0f + 88.0f));
                float cut = (1.0f - NovigenTerrain.smooth(0.03f, 0.10f, line)) * swarm * steep;
                float deep = Math.min(4.0f, g.ice * 0.4f) * cut;
                g.height -= deep;
                g.ice -= deep;
            }
        }
        // broad round swells, so the snow fields roll instead of lying flat
        float swell = this.noise.noise2(wx / 230.0f + 151.0f, wz / 230.0f - 63.0f) * 8.0f + this.noise.noise2(wx / 118.0f - 27.0f, wz / 118.0f + 44.0f) * 3.0f;
        g.height += swell * NovigenTerrain.smooth(8.0f, 34.0f, g.height);
        g.height = Math.max(g.height, 0.0f);
    }

    /** Blocks over the sea level from where on the ground of the Arctic is under snow all year: only the low coasts are not. */
    static final float SNOW_LINE = 22.0f;

    /** Whether a column of land belongs to the ice cap and the snowy heights rather than the tundra; the border between the two wanders. */
    static boolean isIceCountry(NoiseGenerator n, Ground g, int wx, int wz) {
        float wander = n.noise2(wx / 58.0f + 7.0f, wz / 58.0f + 91.0f) * 9.0f + n.noise2(wx / 14.0f - 3.0f, wz / 14.0f + 5.0f) * 2.0f;
        return g.ice > 1.0f || g.height + wander > SNOW_LINE;
    }

    /**
     * The ground height of a column near a landmass.
     *
     * @param natural the height of the ordinary terrain there, its land already withdrawn by {@link #retreat}
     */
    float height(Site s, int wx, int wz, float natural, int seaLevel) {
        if (s.distance(wx, wz) > LAND_RADIUS + 1000.0f) return natural; // beyond the corners of the map
        Ground g = ground(s, wx, wz, new Ground());
        if (g.land()) return seaLevel + g.height;
        // the open sea has the landscape of Arctic Serene: the higher of the two floors, rounded where they meet, but never out of the water
        float map = seaLevel + g.height;
        float floor = -NovigenTerrain.smin(-natural, -map, 14.0f);
        return natural >= seaLevel - 2.0f ? Math.max(natural, map) : Math.min(floor, seaLevel - 1.0f);
    }
}
