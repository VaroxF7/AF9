package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Carves a red rock while the world is made. It works like {@code tools/sand_swept_prefabs/carve.py}, which made the prefab files: a few rough masses, then hundreds of upright
 * shards set on their walls and grooves cut into them, dark slits, sand steps, ledges, fins, fallen blocks and stacked beds; at the end the surface is laid in flat plates, every
 * block gets its stone from where it sits, and edges are broken with half blocks. {@link TerraMountain} says which masses.
 *
 * <p>Everything is a function of the random source it is given (only {@link StrictMath} for angles), so the same seed always gives the same rock, block for block.</p>
 *
 * <p>Plans are arrays with one entry per column, {@code x * size + z}; {@code at = column * height + y}. Coordinates are in blocks from the middle of the rock, heights in blocks
 * above the ground.</p>
 */
final class TerraRockChisel {

    static final byte AIR = 0, RED = 1, SPECK = 2, LAYER = 3, DARK = 4, DUSKY = 5, STEP = 6, HALF = 7, GRASS = 8, COARSE = 9, SLIT = 10, SAND = 11, TUFT = 12, BUSH = 13, CACTUS = 14;
    /** the first layer above the ground; so much rock lies below it, for the ground falls away under a mountain that stands on a slope */
    static final int GROUND = 22;
    /** what is set beside the rock, on the bare ground, begins this far below it */
    private static final int SUNK = -11;
    /** no patch of a wall, no patch of a top is smaller than this many blocks */
    private static final int LEAST = 3, FLAT = 5;

    /** How far a wall stands back (blocks) at a share of its height. */
    interface Profile {
        double back(double share);
    }

    final SplittableRandom r;
    /** width and length, height */
    final int size, high;
    private final int area;
    private final byte[] m;
    /** what the smoothing leaves alone: slits and the necks of the stacks */
    private final boolean[] hold;
    /** 1: only the lower half of the block, 2: only the upper half */
    private final byte[] half;
    /** fins are set on the table instead of at the foot */
    boolean onTable;

    TerraRockChisel(int size, int high, SplittableRandom r) {
        this.size = size;
        this.high = high + GROUND;
        this.r = r;
        area = size * size;
        m = new byte[area * this.high];
        hold = new boolean[m.length];
        half = new byte[m.length];
    }

    double between(double low, double most) {
        return low + r.nextDouble() * (most - low);
    }

    private float x(int column) {
        return column / size - size * 0.5f + 0.5f;
    }

    private float z(int column) {
        return column % size - size * 0.5f + 0.5f;
    }

    /** the column at a place, the nearest one if it lies outside */
    private int columnAt(double x, double z) {
        return Math.max(0, Math.min(size - 1, (int) Math.floor(x + size * 0.5))) * size + Math.max(0, Math.min(size - 1, (int) Math.floor(z + size * 0.5)));
    }

    // ------------------------------------------------------------------------------------------------------------ plans

    /** Smooth noise, about -2 to 2, with bumps this many blocks wide. */
    float[] noise(double scale) {
        int n = (int) Math.ceil(size / scale) + 4;
        float[] grid = lattice(n * n), out = new float[area];
        double ox = 1.0 + r.nextDouble(), oz = 1.0 + r.nextDouble();
        for (int x = 0; x < size; x++) {
            double ax = x / scale + ox;
            int i = (int) ax;
            float fx = ease((float) (ax - i));
            for (int z = 0; z < size; z++) {
                double az = z / scale + oz;
                int k = (int) az;
                float fz = ease((float) (az - k));
                float a = grid[i * n + k] * (1 - fz) + grid[i * n + k + 1] * fz, b = grid[i * n + n + k] * (1 - fz) + grid[i * n + n + k + 1] * fz;
                out[x * size + z] = a * (1 - fx) + b * fx;
            }
        }
        return even(out);
    }

    /** The same in space, with bumps {@code stretch} times as high as wide. */
    float[] noise(double scale, double stretch) {
        double tall = scale * stretch;
        int n = (int) Math.ceil(size / scale) + 4, h = (int) Math.ceil(high / tall) + 4;
        float[] grid = lattice(n * n * h), out = new float[m.length], line = new float[h];
        double ox = 1.0 + r.nextDouble(), oy = 1.0 + r.nextDouble(), oz = 1.0 + r.nextDouble();
        int[] level = new int[high];
        float[] part = new float[high];
        for (int y = 0; y < high; y++) {
            double a = y / tall + oy;
            level[y] = (int) a;
            part[y] = ease((float) (a - level[y]));
        }
        for (int c = 0; c < area; c++) {
            double ax = c / size / scale + ox, az = c % size / scale + oz;
            int i = (int) ax, k = (int) az;
            float fx = ease((float) (ax - i)), fz = ease((float) (az - k));
            int at = (i * n + k) * h, beside = at + h, next = at + n * h, both = next + h;
            for (int q = 0; q < h; q++) line[q] = (grid[at + q] * (1 - fz) + grid[beside + q] * fz) * (1 - fx) + (grid[next + q] * (1 - fz) + grid[both + q] * fz) * fx;
            for (int y = 0; y < high; y++) out[c * high + y] = line[level[y]] * (1 - part[y]) + line[level[y] + 1] * part[y];
        }
        return even(out);
    }

    private float[] lattice(int n) {
        float[] grid = new float[n];
        for (int i = 0; i < n; i++) grid[i] = (float) ((r.nextDouble() + r.nextDouble() + r.nextDouble() + r.nextDouble() - 2.0) * 1.7320508); // near enough to a bell curve
        return grid;
    }

    private static float ease(float t) {
        return t * t * (3.0f - 2.0f * t);
    }

    private static float[] even(float[] values) {
        double sum = 0.0;
        for (float v : values) sum += v * v;
        float by = (float) (1.0 / Math.sqrt(sum / values.length + 1.0e-9));
        for (int i = 0; i < values.length; i++) values[i] *= by;
        return values;
    }

    /** An ellipse of a plan: its middle, half axes and angle in degrees. */
    record Lobe(double x, double z, double a, double b, double turn) {}

    /** How deep each column lies inside the outline these ellipses make together; below 0 outside. */
    float[] plan(double wobble, double scale, Lobe... lobes) {
        float[] wx = noise(scale), wz = noise(scale);
        boolean[] inside = new boolean[area];
        for (Lobe lobe : lobes) {
            double c = StrictMath.cos(StrictMath.toRadians(lobe.turn)), s = StrictMath.sin(StrictMath.toRadians(lobe.turn));
            for (int i = 0; i < area; i++) {
                double dx = x(i) + wx[i] * wobble - lobe.x, dz = z(i) + wz[i] * wobble - lobe.z;
                double u = (dx * c + dz * s) / lobe.a, v = (-dx * s + dz * c) / lobe.b;
                if (u * u + v * v < 1.0) inside[i] = true;
            }
        }
        float[] in = distance(inside, true), out = distance(inside, false);
        for (int i = 0; i < area; i++) in[i] = inside[i] ? in[i] - 0.5f : 0.5f - out[i];
        return in;
    }

    /** The distance of every column that is {@code what} to the nearest one that is not; 0 for the others. */
    private float[] distance(boolean[] plan, boolean what) {
        int far = size * 2;
        int[] along = new int[area]; // along z only
        for (int x = 0; x < size; x++) {
            int run = far;
            for (int z = 0; z < size; z++) along[x * size + z] = run = plan[x * size + z] == what ? Math.min(far, run + 1) : 0;
            run = far;
            for (int z = size - 1; z >= 0; z--) {
                run = plan[x * size + z] == what ? Math.min(far, run + 1) : 0;
                along[x * size + z] = Math.min(along[x * size + z], run);
            }
        }
        float[] out = new float[area];
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                int best = along[x * size + z] * along[x * size + z];
                for (int d = 1; d * d < best && d < size; d++) {
                    if (x >= d) best = Math.min(best, d * d + along[(x - d) * size + z] * along[(x - d) * size + z]);
                    if (x + d < size) best = Math.min(best, d * d + along[(x + d) * size + z] * along[(x + d) * size + z]);
                }
                out[x * size + z] = (float) Math.sqrt(best);
            }
        }
        return out;
    }

    /** The plan without its thin parts and single columns. */
    boolean[] opened(boolean[] plan) {
        return spread(spread(plan, false), true);
    }

    /** The plan without the patches of fewer than {@code least} columns, where a step of more than two blocks between their tops parts two patches. */
    boolean[] patches(boolean[] plan, int least) {
        boolean[] out = plan.clone(), seen = new boolean[area];
        int[] tops = tops();
        IntArrayList patch = new IntArrayList();
        for (int c = 0; c < area; c++) {
            if (!plan[c] || seen[c]) continue;
            patch.clear();
            patch.add(c);
            seen[c] = true;
            for (int i = 0; i < patch.size(); i++) {
                int here = patch.getInt(i);
                for (int beside : new int[] {here - 1, here + 1, here - size, here + size}) {
                    if (beside < 0 || beside >= area || !plan[beside] || seen[beside] || Math.abs(tops[beside] - tops[here]) > 2) continue;
                    seen[beside] = true;
                    patch.add(beside);
                }
            }
            if (patch.size() < least) for (int i = 0; i < patch.size(); i++) out[patch.getInt(i)] = false;
        }
        return out;
    }

    private boolean[] spread(boolean[] plan, boolean grow) {
        boolean[] out = plan.clone();
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                int i = x * size + z;
                if (plan[i] == grow) continue;
                if (x > 0 && plan[i - size] == grow || x < size - 1 && plan[i + size] == grow || z > 0 && plan[i - 1] == grow || z < size - 1 && plan[i + 1] == grow) out[i] = grow;
            }
        }
        return out;
    }

    private void blur(float[] plan, double by) {
        int k = (int) Math.ceil(by * 3.0);
        float[] weight = new float[k + 1], line = new float[size];
        float sum = 0.0f;
        for (int i = 0; i <= k; i++) sum += (i == 0 ? 1 : 2) * (weight[i] = (float) StrictMath.exp(-i * i / (2.0 * by * by)));
        for (int way = 0; way < 2; way++) {
            int step = way == 0 ? 1 : size, other = way == 0 ? size : 1;
            for (int a = 0; a < size; a++) {
                for (int i = 0; i < size; i++) line[i] = plan[a * other + i * step];
                for (int i = 0; i < size; i++) {
                    float v = 0.0f;
                    for (int d = -k; d <= k; d++) v += weight[Math.abs(d)] * line[Math.max(0, Math.min(size - 1, i + d))];
                    plan[a * other + i * step] = v / sum;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ masses

    /** Fills the air of one column from {@code low} to {@code top}, heights above the ground, both included. */
    private void fill(int column, int low, int top, byte what) {
        for (int y = Math.max(0, low + GROUND); y <= Math.min(high - 1, top + GROUND); y++) if (m[column * high + y] == AIR) m[column * high + y] = what;
    }

    /** A mass with walls: where the plan is deeper than its wall stands back, up to {@code top}. */
    void body(float[] plan, float[] top, double rough, Profile profile) {
        float most = 1.0f;
        for (int c = 0; c < area; c++) if (plan[c] > -4.0f) most = Math.max(most, top[c]);
        float[] back = new float[high], n = noise(7.0, 2.2);
        for (int y = 0; y < high; y++) back[y] = (float) profile.back(Math.max(0.0, Math.min(1.0, (y - GROUND) / (double) most)));
        for (int c = 0; c < area; c++) {
            if (plan[c] < -8.0f) continue;
            for (int y = 0; y < high; y++) {
                int at = c * high + y;
                if (m[at] == AIR && (y < GROUND ? plan[c] > back[GROUND] : y - GROUND <= top[c] && plan[c] > back[y] + n[at] * rough)) m[at] = RED;
            }
        }
    }

    /** Height of the highest rock of each column above the ground, {@code -GROUND - 1} where there is none. */
    int[] tops() {
        int[] out = new int[area];
        for (int c = 0; c < area; c++) out[c] = top(c);
        return out;
    }

    private int top(int column) {
        int y = high - 1;
        while (y >= 0 && m[column * high + y] == AIR) y--;
        return y - GROUND;
    }

    // ------------------------------------------------------------------------------------------------------------ walls

    private boolean inside(int x, int z) {
        return x > 0 && z > 0 && x < size - 1 && z < size - 1;
    }

    /** All cells between two heights with air beside them, only where the plan is deeper than {@code least} (all if it is null). */
    private IntArrayList walls(int low, int top, float[] plan, float least, float most) {
        IntArrayList out = new IntArrayList();
        int from = Math.max(0, GROUND + low), to = Math.min(high - 1, GROUND + top);
        for (int x = 1; x < size - 1; x++) {
            for (int z = 1; z < size - 1; z++) {
                int c = x * size + z;
                if (plan != null && (plan[c] <= least || plan[c] >= most)) continue;
                for (int y = from; y <= to; y++) {
                    int at = c * high + y;
                    if (m[at] != AIR && (m[at - high] == AIR || m[at + high] == AIR || m[at - size * high] == AIR || m[at + size * high] == AIR)) out.add(at);
                }
            }
        }
        return out;
    }

    /** The way out of the rock at a cell of its wall, not yet of length 1. */
    private void outwards(int at, int far, int up, float[] out) {
        int c = at / high, y = at % high, x = c / size, z = c % size;
        float nx = 0.0f, nz = 0.0f;
        for (int i = -far; i <= far; i++) {
            for (int k = -far; k <= far; k++) {
                if (i == 0 && k == 0 || x + i < 0 || z + k < 0 || x + i >= size || z + k >= size) continue;
                int n = 0, column = ((x + i) * size + z + k) * high;
                for (int q = Math.max(0, y - up); q <= Math.min(high - 1, y + up); q++) if (m[column + q] == AIR) n++;
                float w = n / (float) (i * i + k * k + 2);
                nx += i * w;
                nz += k * w;
            }
        }
        out[0] = nx;
        out[1] = nz;
    }

    /** Stones and how often each is drawn. */
    record Mix(byte[] stones, int[] shares, int sum) {
        static Mix of(int... pairs) {
            byte[] stones = new byte[pairs.length / 2];
            int[] shares = new int[stones.length];
            int sum = 0;
            for (int i = 0; i < stones.length; i++) {
                stones[i] = (byte) pairs[2 * i];
                sum += shares[i] = pairs[2 * i + 1];
            }
            return new Mix(stones, shares, sum);
        }

        byte draw(SplittableRandom r) {
            int n = r.nextInt(sum), i = 0;
            while (n >= shares[i]) n -= shares[i++];
            return stones[i];
        }
    }

    private static final Mix WALL = Mix.of(RED, 66, SPECK, 17, LAYER, 6, DARK, 8, DUSKY, 1), PLAIN_WALL = Mix.of(RED, 14, DARK, 1), CHIPS = Mix.of(RED, 6, SPECK, 3, DARK, 1, LAYER, 1);

    /** Sizes of shards in blocks, from and to: width, depth, how far up and down they reach from where they sit. */
    record Shards(double wide, double wider, double deep, double deeper, double up, double upmost, double down, double downmost) {}

    /**
     * Sets upright pieces on the walls. {@code hang}: the share that ends in a point below, the others end in one above; {@code cut}: the share that is cut out of the wall
     * instead of set on it; {@code taper}: how pointed they are.
     */
    private void shards(int count, Shards sizes, Mix mix, IntArrayList walls, double hang, double taper, double cut) {
        if (walls.isEmpty()) return;
        int[] tops = tops();
        float[] way = new float[2];
        for (int n = 0; n < count; n++) {
            int seat = walls.getInt(r.nextInt(walls.size())), column = seat / high, y0 = seat % high, x0 = column / size, z0 = column % size;
            double half = between(sizes.wide, sizes.wider) / 2.0, deep = between(sizes.deep, sizes.deeper), up = between(sizes.up, sizes.upmost), down = between(sizes.down, sizes.downmost);
            boolean hanging = r.nextDouble() < hang, cutting = r.nextDouble() < cut;
            byte what = mix.draw(r);
            outwards(seat, 4, 2, way);
            double k = Math.sqrt(way[0] * way[0] + way[1] * way[1]);
            if (k < 1.0e-4) continue;
            double nx = way[0] / k, nz = way[1] / k;
            int reach = (int) (Math.max(Math.max(half, deep), 1.0) + 1.5);
            for (int i = -reach; i <= reach; i++) {
                for (int j = -reach; j <= reach; j++) {
                    if (!inside(x0 + i, z0 + j)) continue;
                    double a = Math.abs(-i * nz + j * nx), b = i * nx + j * nz;
                    if (a > half || b > deep || b < (cutting ? -deep : -1.6)) continue;
                    double lean = a * taper + (cutting ? 0.0 : Math.max(0.0, b) * 0.9);
                    int low = Math.max(0, (int) Math.ceil(hanging ? y0 - down + lean : y0 - down)), top = (int) Math.min(hanging ? y0 + up : y0 + up - lean, tops[column] + GROUND);
                    if (cutting && low <= GROUND + 1) continue;
                    int at = ((x0 + i) * size + z0 + j) * high;
                    for (int y = low; y <= Math.min(top, high - 1); y++) {
                        if (cutting) {
                            if (m[at + y] != STEP) m[at + y] = AIR;
                        } else if (m[at + y] != SLIT) {
                            m[at + y] = what;
                        }
                    }
                }
            }
        }
    }

    /** The walls of a mass: buttresses, then shards, then splinters and grooves. Only where the plan lies between {@code least} and {@code most}. */
    void dress(int low, int top, double dense, float[] plan, float least, float most) {
        double h = top - low + 6;
        int n = walls(low, top, plan, least, most).size();
        shards((int) (n / 330.0 * dense), new Shards(9, 17, 1.6, 4, 3, h * 0.5, h * 0.3, h * 0.75), PLAIN_WALL, walls(low, top, plan, least, most), 0.55, 1.0, 0.25);
        shards((int) (n / 75.0 * dense), new Shards(3.5, 7, 1, 2.4, 2, h * 0.35, h * 0.2, h * 0.55), WALL, walls(low, top, plan, least, most), 0.62, 1.6, 0.18);
        shards((int) (n / 48.0 * dense), new Shards(2.6, 4.6, 0.7, 1.5, 1, h * 0.22, h * 0.1, h * 0.36), WALL, walls(low, top, plan, least, most), 0.6, 2.0, 0.15);
    }

    /** Fine relief on the walls: standing plates two or three blocks wide, some set back, some set forward by one block. */
    void flute(double share) {
        float[] way = new float[2];
        for (int turn = 0; turn < 2; turn++) {
            boolean[] alongX = upright(share), alongZ = upright(share);
            IntArrayList change = new IntArrayList();
            if (turn == 0) {
                IntArrayList walls = walls(1, high, null, 0, 0);
                for (int i = 0; i < walls.size(); i++) {
                    int at = walls.getInt(i);
                    if (m[at] < RED || m[at] > DUSKY) continue;
                    outwards(at, 2, 1, way);
                    int c = at / high, y = at % high;
                    if (Math.abs(way[0]) > Math.abs(way[1]) ? alongZ[c % size * high + y] : alongX[c / size * high + y]) change.add(at);
                }
                for (int i = 0; i < change.size(); i++) m[change.getInt(i)] = AIR;
            } else {
                for (int x = 1; x < size - 1; x++) {
                    for (int z = 1; z < size - 1; z++) {
                        for (int y = GROUND + 1; y < high - 1; y++) {
                            int at = (x * size + z) * high + y;
                            if (m[at] != AIR || m[at + 1] == AIR) continue; // only below rock: no steps one block wide on the tops
                            boolean e = m[at - size * high] != AIR || m[at + size * high] != AIR, s = m[at - high] != AIR || m[at + high] != AIR;
                            if (e && alongZ[z * high + y] || s && alongX[x * high + y]) change.add(at);
                        }
                    }
                }
                for (int i = 0; i < change.size(); i++) m[change.getInt(i)] = RED;
            }
        }
    }

    /** Standing plates on a plane (along, up), two or three wide and four to nine high: narrower ones make a wall look torn. */
    private boolean[] upright(double share) {
        boolean[] out = new boolean[size * high];
        for (int i = 0; i < size; ) {
            int wide = 2 + r.nextInt(2);
            for (int j = -r.nextInt(9); j < high; ) {
                int run = 4 + r.nextInt(6);
                if (r.nextDouble() < share) {
                    for (int a = i; a < Math.min(size, i + wide); a++) for (int y = Math.max(0, j); y < Math.min(high, j + run); y++) out[a * high + y] = true;
                }
                j += run;
            }
            i += wide;
        }
        return out;
    }

    /** Dark gaps that run along the wall for a stretch, always at one height. */
    void slits(int count, double shortest, double longest, int low, int top) {
        for (int n = 0; n < count; n++) {
            IntArrayList walls = walls(low, top, null, 0, 0);
            if (walls.isEmpty()) return;
            int seat = walls.getInt(r.nextInt(walls.size())), y = seat % high;
            double far = between(shortest, longest) / 2.0;
            float sx = x(seat / high), sz = z(seat / high);
            boolean[] slab = new boolean[area], rim = new boolean[area];
            for (int c = 0; c < area; c++) slab[c] = m[c * high + y] != AIR;
            float[] deep = distance(slab, true);
            for (int c = 0; c < area; c++) rim[c] = slab[c] && deep[c] <= 2.6f && (x(c) - sx) * (x(c) - sx) + (z(c) - sz) * (z(c) - sz) < far * far;
            boolean[] wider = spread(rim, true);
            for (int c = 0; c < area; c++) {
                if (!slab[c] || !wider[c]) continue;
                int at = c * high + y;
                m[at] = rim[c] ? AIR : SLIT;
                for (int q = -1; q <= 1; q++) hold[at + q] = true;
                // the lips are the hardest stone
                if (rim[c]) for (int q = -1; q <= 1; q += 2) if (m[at + q] != AIR) m[at + q] = SPECK;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ tops and foot

    /**
     * Sand steps on the tops of these columns, gently rolling, in half blocks. {@code bed}: blocks of sandstone under them, {@code soil}: the share with dry grass,
     * {@code climb}: how much higher the middle lies.
     */
    void cover(boolean[] where, int bed, double roll, double scale, double soil, double climb) {
        float[] rise = noise(scale), thin = noise(9), green = noise(11);
        for (int c = 0; c < area; c++) rise[c] = (float) (rise[c] * roll + roll * 0.6);
        blur(rise, 1.2);
        float[] edge = distance(where, true);
        float[] sorted = new float[area];
        int n = 0;
        for (int c = 0; c < area; c++) if (where[c]) sorted[n++] = green[c];
        Arrays.sort(sorted, 0, n);
        float limit = soil > 0.0 && n > 0 ? sorted[Math.min(n - 1, (int) (n * (1.0 - soil)))] : 99.0f;
        for (int c = 0; c < area; c++) {
            if (!where[c]) continue;
            int top = top(c) + GROUND;
            if (top < 1) continue;
            for (int i = 0; i < (bed > 1 && thin[c] > 0.6f ? bed - 1 : bed) && top - i >= 0; i++) if (m[c * high + top - i] != AIR) m[c * high + top - i] = STEP;
            double up = Math.max(0.0f, rise[c]) * Math.max(0.0, Math.min(1.0, (edge[c] - 1.0) / 5.0)) + climb * (1.0 - StrictMath.exp(-Math.max(0.0, edge[c] - 1.0) / 9.0));
            int halves = (int) Math.round(up * 2.0), last = Math.min(high - 2, top + halves / 2);
            for (int y = top + 1; y <= last; y++) m[c * high + y] = STEP;
            if (green[c] > limit && edge[c] > 3.0f) {
                m[c * high + last] = green[c] > limit + 0.25f ? GRASS : COARSE;
            } else if ((halves & 1) == 1) {
                m[c * high + last + 1] = HALF;
            }
        }
    }

    /** A slope of sand steps at the foot. */
    record Fan(double x, double z, double high, double reach, double squash, double turn) {}

    void fans(List<Fan> fans) {
        float[] wx = noise(15), wz = noise(15), h = new float[area];
        for (Fan fan : fans) {
            double c = StrictMath.cos(StrictMath.toRadians(fan.turn)), s = StrictMath.sin(StrictMath.toRadians(fan.turn));
            for (int i = 0; i < area; i++) {
                double dx = x(i) + wx[i] * 2.2 - fan.x, dz = z(i) + wz[i] * 2.2 - fan.z, u = dx * c + dz * s, v = (-dx * s + dz * c) / fan.squash;
                double q = 1.0 - Math.sqrt(u * u + v * v) / fan.reach;
                if (q > 0.0) h[i] = Math.max(h[i], (float) (fan.high * StrictMath.pow(q, 1.15) + 0.5));
            }
        }
        blur(h, 0.8);
        for (int c = 0; c < area; c++) {
            int halves = Math.round(h[c] * 2.0f);
            if (halves % 4 == 3) halves--; // some steps are whole blocks
            if (halves <= 0) continue;
            fill(c, -GROUND, halves / 2 - 1, STEP);
            if ((halves & 1) == 1 && halves > 1 && m[c * high + GROUND + halves / 2] == AIR) m[c * high + GROUND + halves / 2] = HALF;
        }
    }

    /** A flat bed at the foot with a dark seam under its edge and sand on it. */
    void ledge(Lobe lobe, int top) {
        float[] d = plan(1.8, 10, lobe), sand = noise(9);
        for (int c = 0; c < area; c++) {
            float e = d[c] + 0.4f;
            if (e <= 0.2f) continue;
            if (e > 1.2f) fill(c, -GROUND, top - 4, SPECK);
            if (e > 2.6f) fill(c, top - 3, top - 3, SLIT);
            fill(c, top - 2, top - 1, RED);
            fill(c, top, top, SPECK);
            if (e > 1.7f && top(c) == top) {
                m[c * high + GROUND + top] = STEP;
                if (e > 3.2f && sand[c] > 0.3f) m[c * high + GROUND + top + 1] = HALF;
            }
        }
    }

    /** A broken piece that stands on its own, pointed, its top cut in steps. */
    void fin(double fx, double fz, double wide, double tall) {
        double turn = between(0.0, Math.PI), c = StrictMath.cos(turn), s = StrictMath.sin(turn), narrow = wide * between(0.55, 0.9), slope = between(-0.5, 0.5);
        int base = Math.max(SUNK, top(columnAt(fx, fz)));
        if (base < 60 && !onTable) base = Math.min(base, 10);
        int reach = (int) wide + 3, middle = columnAt(fx, fz);
        for (int i = -reach; i <= reach; i++) {
            for (int k = -reach; k <= reach; k++) {
                if (!inside(middle / size + i, middle % size + k)) continue;
                int column = middle + i * size + k;
                double dx = x(column) - fx, dz = z(column) - fz, u = dx * c + dz * s, v = -dx * s + dz * c, far = Math.max(Math.abs(u) / wide, Math.abs(v) / narrow);
                if (far >= 1.0) continue;
                int top = (int) Math.round(base + tall * (1.0 - 0.5 * far * Math.sqrt(far)) + slope * u - 1.0);
                fill(column, onTable ? base - 3 : -GROUND, top, RED);
                for (int y = Math.max(0, top - 1 + GROUND); y < high; y++) if (m[column * high + y] == RED && y <= top + GROUND) m[column * high + y] = SPECK;
            }
        }
    }

    /** Fallen blocks. */
    void heap(double hx, double hz, int pieces) {
        for (int n = 0; n < pieces; n++) {
            double px = hx + (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) * 5.2, pz = hz + (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) * 5.2, a = between(1.0, 2.1), b = between(1.0, 1.8);
            int h = 1 + r.nextInt(3), middle = columnAt(px, pz);
            byte what = r.nextBoolean() ? SPECK : RED;
            for (int i = -3; i <= 3; i++) {
                for (int k = -3; k <= 3; k++) {
                    if (!inside(middle / size + i, middle % size + k)) continue;
                    int c = middle + i * size + k;
                    if (Math.abs(x(c) - px) < a && Math.abs(z(c) - pz) < b) fill(c, -GROUND, h - 1, what);
                }
            }
        }
    }

    /** Thick beds one on the other, a dark slit under each, sand on each, split by upright cracks. {@code back}: how far each stands back from the plan, {@code tx, tz}: how much they climb. */
    void beds(float[] plan, int base, int[] thick, double[] back, double soil, double tx, double tz) {
        int[] low = new int[area], tops = new int[area];
        for (int c = 0; c < area; c++) low[c] = (int) Math.round(base + tx * x(c) + tz * z(c));
        int blocks = size / 3 + 2;
        for (int k = 0; k < thick.length; k++) {
            float[] ragged = lattice(blocks * blocks), crack = noise(9), bumps = noise(14);
            boolean[] lip = new boolean[area];
            for (int c = 0; c < area; c++) {
                double e = plan[c] - back[k] + 0.95 + 0.35 * ragged[c / size / 3 * blocks + c % size / 3] - (Math.abs(crack[c]) < 0.12f ? 3.2 : 0.0);
                tops[c] = (int) Math.round(low[c] + thick[k] * Math.max(0.6, Math.min(1.5, 1.0 + (tx * x(c) + tz * z(c)) / 9.0)) + bumps[c] * 0.5);
                if (e <= 0.8) continue;
                fill(c, base - 3, low[c] - 1, RED);
                if (e > 1.6) fill(c, low[c], low[c], SLIT);
                fill(c, low[c] + 1, tops[c], RED);
                for (int y = Math.max(low[c] + 1, tops[c] - 1) + GROUND; y < Math.min(high, tops[c] + 1 + GROUND); y++) if (m[c * high + y] == RED) m[c * high + y] = SPECK;
                lip[c] = top(c) >= low[c];
            }
            boolean last = k + 1 == thick.length;
            cover(lip, 1, last ? 1.6 : 0.8, 15, last ? soil : 0.0, 0.0);
            for (int c = 0; c < area; c++) low[c] = tops[c] + 1;
        }
        IntArrayList walls = walls(base, high, plan, -4.0f, 999.0f);
        shards(walls.size() / 40, new Shards(1.4, 4, 0.4, 1.4, 0, 2, 1, 5), CHIPS, walls, 0.6, 1.4, 0.3);
    }

    /** A stack of beds, each narrower and a little beside the one below. */
    void stack(double sx, double sz, double wide, double tall) {
        int middle = columnAt(sx, sz), y = Math.max(SUNK, top(middle)), y0 = y, reach = (int) (wide * 1.4) + 4;
        double ox = 0.0, oz = 0.0, below = wide * 1.35;
        each(middle, reach, c -> {
            if (Math.hypot(x(c) - sx, z(c) - sz) + 0.5 < wide * 1.35) fill(c, y0 < 0 ? -GROUND : y0 - 3, y0 + 2, RED);
        });
        while (y < y0 + tall && y + GROUND < high - 12) {
            double t = (y - y0) / tall, w = Math.max(1.6, Math.min(below, wide * (1.12 - 0.72 * t) * between(0.92, 1.1)));
            int h = 3 + r.nextInt(3 + (int) (3 * (1 - t))), from = y;
            ox += between(-0.35, 0.35);
            oz += between(-0.35, 0.35);
            double cx = sx + ox, cz = sz + oz;
            byte neck = w > 1.8 && r.nextDouble() < 0.6 ? SLIT : SPECK, stone = r.nextDouble() < 0.75 ? RED : SPECK;
            boolean sand = r.nextBoolean() && w > 1.6;
            each(middle, reach, c -> {
                double dx = x(c) - cx, dz = z(c) - cz, far = Math.max(Math.abs(dx), Math.abs(dz)) * 0.55 + Math.sqrt(dx * dx + dz * dz) * 0.5;
                if (far < Math.max(1.2, w - 0.7)) fill(c, from + 1, from + 1, neck);
                if (far < w) fill(c, from + 2, from + 1 + h, stone);
                if (far < w + 0.3) fill(c, from + 1 + h, from + 1 + h, SPECK);
                if (far < w && sand) m[c * high + GROUND + from + 1 + h] = STEP;
                if (far < w + 1.6) for (int q = from; q < from + 2 + h; q++) hold[c * high + GROUND + q] = true;
            });
            y += h + 1;
            below = w;
        }
        float[] near = new float[area];
        each(middle, reach, c -> near[c] = Math.hypot(x(c) - sx, z(c) - sz) < wide + 2.5 ? 1.0f : 0.0f);
        shards((int) (wide * tall * 0.06), new Shards(2.2, 3.2, 0.6, 1.2, 0, 4, 1, 5), CHIPS, walls(y0 + 2, (int) (y0 + tall * 0.85), near, 0.5f, 2.0f), 0.55, 1.6, 0.2);
    }

    private void each(int middle, int reach, java.util.function.IntConsumer column) {
        for (int i = -reach; i <= reach; i++) {
            for (int k = -reach; k <= reach; k++) if (inside(middle / size + i, middle % size + k)) column.accept(middle + i * size + k);
        }
    }

    /** What lies round a big rock: slopes of sand steps and ledges round its outline, broken fins that lean on the wall, fallen blocks. */
    void foot(float[] plan, double wall, int fans, int ledges, int fins, int heaps, double wide) {
        IntArrayList edge = new IntArrayList(), ring = new IntArrayList(), apron = new IntArrayList();
        for (int c = 0; c < area; c++) {
            if (plan[c] < 0.0f && plan[c] > -3.0f) edge.add(c);
            if (plan[c] < -1.0f && plan[c] > -13.0f) ring.add(c);
            if (plan[c] < -10.0f && plan[c] > -24.0f) apron.add(c);
        }
        if (edge.isEmpty() || ring.isEmpty() || apron.isEmpty()) return;
        List<Fan> slopes = new ArrayList<>();
        double start = between(0.0, 360.0);
        for (int i = 0; i < fans + ledges; i++) {
            double want = StrictMath.toRadians(start + i * 5 * 360.0 / (fans + ledges) + between(-20, 20)), wx = StrictMath.cos(want), wz = StrictMath.sin(want);
            int best = edge.getInt(0);
            double most = -2.0;
            for (int k = 0; k < edge.size(); k++) {
                int c = edge.getInt(k);
                double to = (x(c) * wx + z(c) * wz) / Math.max(1.0, Math.hypot(x(c), z(c)));
                if (to > most) {
                    most = to;
                    best = c;
                }
            }
            double turn = StrictMath.toDegrees(want) + 90.0;
            if (i < fans) {
                slopes.add(new Fan(x(best), z(best), between(4, 8), between(18, 27), between(0.6, 0.9), turn));
            } else {
                ledge(new Lobe(x(best) * 1.05, z(best) * 1.05, between(8, 15) * wide, between(5, 8) * wide, turn), 3 + (int) (1.5 * wide) + r.nextInt((int) (4.5 * wide) + 1));
            }
        }
        fans(slopes);
        for (int i = 0; i < fins; i++) {
            int c = ring.getInt(r.nextInt(ring.size()));
            fin(x(c), z(c), between(1.6, 3.6), between(3, 5) + (1.0 + plan[c] / 13.0) * wall * between(0.05, 0.38));
        }
        for (int i = 0; i < heaps; i++) {
            int c = apron.getInt(r.nextInt(apron.size()));
            heap(x(c), z(c), 2 + r.nextInt(4));
        }
    }

    // ------------------------------------------------------------------------------------------------------------ finish

    private static boolean plant(byte what) {
        return what >= TUFT;
    }

    private static boolean loose(byte what) {
        return what >= STEP && what != SLIT;
    }

    /** the six sides of a cell, each with the four steps beside it in its plane */
    private int[][] sides() {
        int x = size * high, z = high, y = 1;
        return new int[][] {{x, z, -z, y, -y}, {z, x, -x, y, -y}, {-x, z, -z, y, -y}, {-z, x, -x, y, -y}, {y, x, -x, z, -z}, {-y, x, -x, z, -z}};
    }

    /**
     * Makes the surface of flat plates: every face that shows belongs to a patch of at least {@link #LEAST} blocks in one plane ({@link #FLAT} on the tops). A smaller patch
     * that stands out is taken away, one that lies back is filled up.
     */
    private void plates(int rounds) {
        boolean[] seen = new boolean[m.length];
        IntArrayList patch = new IntArrayList(), change = new IntArrayList();
        int[][] sides = sides();
        for (int round = 0; round < rounds; round++) {
            int changed = 0;
            for (int s = 0; s < sides.length; s++) {
                int out = sides[s][0], least = s > 3 ? FLAT : LEAST;
                Arrays.fill(seen, false);
                change.clear();
                for (int x = 1; x < size - 1; x++) {
                    for (int z = 1; z < size - 1; z++) {
                        for (int y = GROUND + 1, at = (x * size + z) * high + y; y < high - 1; y++, at++) {
                            if (m[at] == AIR || seen[at] || !shows(at, out)) continue;
                            patch.clear();
                            patch.add(at);
                            seen[at] = true;
                            int back = 0, air = 0;
                            for (int i = 0; i < patch.size(); i++) {
                                int here = patch.getInt(i);
                                for (int k = 1; k < 5; k++) {
                                    int beside = here + sides[s][k];
                                    if (body(beside + out)) back++; // rock beside the gap before it: it lies back
                                    if (!body(beside)) {
                                        air++; // it stands out
                                    } else if (!seen[beside] && shows(beside, out)) {
                                        seen[beside] = true;
                                        patch.add(beside);
                                    }
                                }
                            }
                            if (patch.size() >= least) continue;
                            if (s > 3 && patch.size() > 2) back = 0; // a small hollow in a top is filled only if it is a hole
                            for (int i = 0; i < patch.size(); i++) change.add(back > air ? patch.getInt(i) + out : -1 - patch.getInt(i));
                        }
                    }
                }
                for (int i = 0; i < change.size(); i++) {
                    int at = change.getInt(i), cell = at < 0 ? -1 - at : at;
                    if (fixed(cell)) continue;
                    if (at < 0) {
                        m[cell] = AIR;
                        changed++;
                    } else if (m[cell] == AIR) {
                        m[cell] = m[cell - out];
                        changed++;
                    }
                }
            }
            if (changed == 0) break;
        }
    }

    private boolean fixed(int at) {
        return hold[at] || loose(m[at]) || m[at] == SLIT;
    }

    /** whole rock or sand, no half block, no plant */
    private boolean body(int at) {
        return m[at] != AIR && m[at] != HALF && !plant(m[at]);
    }

    private boolean shows(int at, int out) {
        int c = at / high;
        return at % high > GROUND && inside(c / size, c % size) && at % high < high - 1 && body(at) && !body(at + out);
    }

    /** Lays the surface in flat plates and takes away what hangs in the air. */
    void settle(int rounds) {
        plates(rounds);
        for (int c = 0; c < area; c++) {
            for (int y = 1; y < high; y++) { // sand whose rock was taken away
                int at = c * high + y;
                if (m[at - 1] == AIR && loose(m[at])) m[at] = AIR;
            }
        }
        IntArrayList lone = new IntArrayList();
        int row = size * high;
        for (int x = 1; x < size - 1; x++) {
            for (int z = 1; z < size - 1; z++) {
                for (int y = GROUND + 1, at = (x * size + z) * high + y; y < high - 1; y++, at++) {
                    if (m[at] != AIR && (m[at - 1] != AIR ? 1 : 0) + (m[at + 1] != AIR ? 1 : 0) + (m[at - high] != AIR ? 1 : 0) + (m[at + high] != AIR ? 1 : 0) + (m[at - row] != AIR ? 1 : 0)
                            + (m[at + row] != AIR ? 1 : 0) < 2) lone.add(at);
                }
            }
        }
        for (int i = 0; i < lone.size(); i++) m[lone.getInt(i)] = AIR;
        boolean[] held = new boolean[m.length];
        IntArrayList open = new IntArrayList();
        for (int c = 0; c < area; c++) {
            if (m[c * high] != AIR) {
                held[c * high] = true;
                open.add(c * high);
            }
        }
        while (!open.isEmpty()) {
            int at = open.popInt(), y = at % high, c = at / high;
            if (y > 0) hold(held, open, at - 1);
            if (y < high - 1) hold(held, open, at + 1);
            if (c % size > 0) hold(held, open, at - high);
            if (c % size < size - 1) hold(held, open, at + high);
            if (c >= size) hold(held, open, at - row);
            if (c < area - size) hold(held, open, at + row);
        }
        for (int i = 0; i < m.length; i++) if (!held[i]) m[i] = AIR;
    }

    private void hold(boolean[] held, IntArrayList open, int at) {
        if (held[at] || m[at] == AIR) return;
        held[at] = true;
        open.add(at);
    }

    /**
     * Nothing heavy on something thin. A column carries as long as its rock goes on without a gap; the part that carries may grow by one block outwards every three layers, so a
     * mushroom's cap finds nothing to stand on. Rock farther than {@code most} blocks from what carries is taken away.
     */
    void bear(float most) {
        boolean[] carries = new boolean[area];
        for (int c = 0; c < area; c++) carries[c] = m[c * high + GROUND] != AIR;
        for (int y = GROUND + 1; y < high; y++) {
            boolean[] wider = y % 3 == 0 ? spread(carries, true) : carries;
            boolean any = false;
            for (int c = 0; c < area; c++) {
                carries[c] = wider[c] && m[c * high + y] != AIR && m[c * high + y - 1] != AIR;
                any |= carries[c];
            }
            float[] far = distance(carries, false);
            for (int c = 0; c < area; c++) if (!any || far[c] > most) m[c * high + y] = AIR;
        }
    }

    /** How deep the footing goes for each block it gets wider. */
    private static final double STEEP = 4.0;

    /**
     * The rock goes on below the ground, wider the deeper it gets, so on a mountain side it comes out of the slope in one piece. What only lies on the ground (sand, fallen
     * blocks) keeps one layer under it and has a gap below that: {@link TerraPrefab} lets it follow the ground.
     */
    private void root() {
        boolean[] lies = lying(), body = new boolean[area];
        for (int c = 0; c < area; c++) {
            body[c] = m[c * high + GROUND] != AIR && !lies[c];
            // sand that has grown together with the rock over it is a part of it
            for (int at = c * high + GROUND; body[c] && loose(m[at]); at++) m[at] = RED;
        }
        float[] in = distance(body, true), far = distance(body, false), rough = noise(5), deeper = noise(5);
        for (int c = 0; c < area; c++) far[c] -= in[c];
        float[] smooth = far.clone();
        blur(smooth, 1.6);
        for (int c = 0; c < area; c++) {
            boolean stands = m[c * high + GROUND] != AIR, grown = false;
            for (int under = 1; under <= GROUND; under++) {
                int at = c * high + GROUND - under;
                double fade = Math.min(1.0, (under - 1) / 5.0), depth = under / (double) GROUND; // the grooves of the wall over the ground run out
                double out = far[c] * (1.0 - fade) + smooth[c] * fade - (under - 1) / STEEP + 1.3 * fade * (rough[c] * (1.0 - depth) + deeper[c] * depth);
                grown |= out <= 0.0 && inside(c / size, c % size);
                if (lies[c] && under == 1) {
                    if (m[at] == AIR) m[at] = m[at + 1] == HALF ? STEP : m[at + 1];
                } else if (!body[c] && (!grown || stands && under == 2)) {
                    m[at] = AIR;
                } else if (m[at] == AIR || loose(m[at])) {
                    m[at] = RED;
                }
            }
        }
    }

    /** The columns where only sand or a small stone lies on the ground. */
    private boolean[] lying() {
        boolean[] lies = new boolean[area], stone = new boolean[area], seen = new boolean[area];
        int[] tall = new int[area];
        for (int c = 0; c < area; c++) {
            for (int at = c * high + GROUND; tall[c] < high - GROUND && m[at] != AIR; at++, tall[c]++) if (!loose(m[at])) stone[c] = true;
            lies[c] = tall[c] > 0 && !stone[c];
        }
        IntArrayList patch = new IntArrayList();
        for (int c = 0; c < area; c++) {
            if (!stone[c] || seen[c]) continue;
            patch.clear();
            patch.add(c);
            seen[c] = true;
            int most = 0;
            for (int i = 0; i < patch.size(); i++) {
                int here = patch.getInt(i);
                most = Math.max(most, tall[here]);
                for (int beside : new int[] {here - 1, here + 1, here - size, here + size}) {
                    if (beside < 0 || beside >= area || !stone[beside] || seen[beside]) continue;
                    seen[beside] = true;
                    patch.add(beside);
                }
            }
            if (patch.size() < 60 && most <= 7) for (int i = 0; i < patch.size(); i++) lies[patch.getInt(i)] = true;
        }
        return lies;
    }

    /** a number 0 to 1 for every plate of a wall of uneven bricks */
    private float[] bricks(int wide, int wider, int tall, int taller) {
        float[] out = new float[m.length];
        for (int y = 0; y < high; ) {
            int h = tall + r.nextInt(taller - tall + 1);
            int[] along = cuts(wide, wider), across = cuts(wide, wider);
            int n = across[size - 1] + 1;
            float[] table = new float[(along[size - 1] + 1) * n];
            for (int i = 0; i < table.length; i++) table[i] = (float) r.nextDouble();
            for (int c = 0; c < area; c++) Arrays.fill(out, c * high + y, c * high + Math.min(high, y + h), table[along[c / size] * n + across[c % size]]);
            y += h;
        }
        return out;
    }

    private int[] cuts(int wide, int wider) {
        int[] out = new int[size];
        int left = 1 + r.nextInt(wider), n = 0;
        for (int i = 0; i < size; i++) {
            if (left-- == 0) {
                left = wide + r.nextInt(wider - wide + 1) - 1;
                n++;
            }
            out[i] = n;
        }
        return out;
    }

    /** The stone of every block that shows, from where it sits. */
    private void texture(double tall) {
        float[] patch = noise(7, 2.0), tint = bricks(2, 4, 3, 7), fine = noise(3), wide = noise(9, 1.0), deep = noise(4);
        for (int c = 0; c < area; c++) {
            double ragged = 2.6 + 1.1 * deep[c] + 1.2 * (tint[c * high] - 0.5);
            int sand = high + 9; // height of the sand over this block
            for (int y = high - 1; y >= 0; y--) {
                int at = c * high + y;
                byte what = m[at];
                if (what >= STEP && what != SLIT && !plant(what)) sand = y;
                if (what < RED || what > DUSKY) continue;
                byte stone = RED;
                if (fine[c] + 0.5f * wide[at] > 2.35f) stone = LAYER; // upright seams of mud
                if (patch[at] + 1.2f * (tint[at] - 0.5f) > 1.5f) stone = SPECK;
                boolean rim = sand - y >= 1 && sand - y <= 5 && ragged >= sand - y; // granite under the sand, with a ragged lower edge
                double up = (y - GROUND) / tall;
                if (rim) stone = SPECK;
                else if (up + 0.05 * patch[at] < 0.11 && up > -0.2) stone = DUSKY;
                m[at] = stone;
            }
        }
        calm();
        for (int i = 0; i < m.length; i++) if (m[i] == SLIT) m[i] = DARK;
    }

    /** A single block that differs from all blocks beside it takes the stone most of them have. */
    private void calm() {
        int row = size * high;
        int[] beside = {1, -1, high, -high, row, -row};
        int[] n = new int[DUSKY + 1];
        for (int round = 0; round < 2; round++) {
            byte[] was = m.clone();
            for (int x = 1; x < size - 1; x++) {
                for (int z = 1; z < size - 1; z++) {
                    for (int y = 1, at = (x * size + z) * high + 1; y < high - 1; y++, at++) {
                        if (was[at] < RED || was[at] > DUSKY) continue;
                        Arrays.fill(n, 0);
                        for (int d : beside) if (was[at + d] >= RED && was[at + d] <= DUSKY) n[was[at + d]]++;
                        if (n[was[at]] > 1) continue;
                        byte best = was[at];
                        for (byte s = RED; s <= DUSKY; s++) if (n[s] > n[best]) best = s;
                        if (n[best] > 1) m[at] = best;
                    }
                }
            }
        }
    }

    private static final float[] AROUND = {0.0545f, 0.2442f, 0.4026f, 0.2442f, 0.0545f};

    /** the share of rock in the five by five cells round a cell, near ones count more */
    private float near(int at) {
        float sum = 0.0f;
        for (int i = -2; i <= 2; i++) for (int k = -2; k <= 2; k++) if (m[at + (i * size + k) * high] != AIR && !plant(m[at + (i * size + k) * high])) sum += AROUND[i + 2] * AROUND[k + 2];
        return sum;
    }

    /** Rounds every ledge, edge and overhang with half blocks: where the rock beside a top goes on upward the corner is filled, where it falls away the edge is taken down. */
    private void halves() {
        for (int way = 1; way >= -1; way -= 2) { // tops, then undersides
            byte[] mark = new byte[m.length];
            for (int x = 2; x < size - 2; x++) {
                for (int z = 2; z < size - 2; z++) {
                    int c = (x * size + z) * high;
                    for (int y = GROUND + (way > 0 ? 1 : 3); y < high - 3; y++) {
                        int at = c + y;
                        if (m[at] == AIR || m[at + way] != AIR || loose(m[at]) || half[at] != 0) continue;
                        float rise = (near(at + way) + 0.5f * near(at + 2 * way) - (1.0f - near(at)) - 0.5f * (1.0f - near(at - way))) / 1.5f;
                        if (rise > 0.12f && m[at + 2 * way] == AIR) mark[at] = 1;
                        else if (rise < -0.12f && m[at - way] != AIR) mark[at] = 2;
                    }
                }
            }
            for (int x = 2; x < size - 2; x++) {
                for (int z = 2; z < size - 2; z++) {
                    int c = (x * size + z) * high;
                    for (int y = GROUND; y < high - 3; y++) {
                        int at = c + y;
                        if (mark[at] == 0) continue;
                        boolean lone = true;
                        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) if ((i != 0 || k != 0) && mark[at + (i * size + k) * high] == mark[at]) lone = false;
                        if (lone) continue;
                        byte part = (byte) (way > 0 ? 1 : 2);
                        if (mark[at] == 2) {
                            half[at] = part;
                        } else {
                            m[at + way] = m[at];
                            half[at + way] = part;
                        }
                    }
                }
            }
        }
    }

    /** Dry plants: thick along the steps and in the hollows, thin on the open tables. */
    private void grow() {
        float[] patch = noise(6);
        for (int x = 1; x < size - 1; x++) {
            for (int z = 1; z < size - 1; z++) {
                int c = x * size + z, y = top(c) + GROUND, at = c * high + y;
                if (y < GROUND || y + 4 >= high || m[at] == HALF || half[at] != 0) continue;
                byte what = m[at];
                boolean sandy = loose(what);
                double roll = r.nextDouble(), many = Math.max(0.15, 1.0 + 0.9 * patch[c]);
                int tall = 1 + r.nextInt(3);
                if (sandy && roll < 0.004) {
                    boolean free = true;
                    for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) for (int q = 1; q < 4; q++) if (m[at + (i * size + k) * high + q] != AIR) free = false;
                    if (!free) continue;
                    m[at] = SAND;
                    for (int q = 1; q <= tall; q++) m[at + q] = CACTUS;
                } else if (sandy && roll < 0.004 + 0.012 * many) {
                    if (what == STEP) m[at] = SAND;
                    m[at + 1] = BUSH;
                } else if (roll < 0.004 + 0.112 * many * (sandy ? 1.0 : 0.12)) {
                    m[at + 1] = TUFT;
                }
            }
        }
    }

    /** Gives every block its stone, breaks the edges with half blocks, grows the plants and makes a prefab of it. {@code tall}: the height the stones are spread over. */
    TerraPrefab finish(String name, double tall) {
        bear(5.5f);
        settle(4);
        root();
        texture(tall);
        halves();
        grow();
        List<BlockState> palette = new ArrayList<>();
        palette.add(null);
        String slab = "_slab[type=bottom,waterlogged=false]", hanging = "_slab[type=top,waterlogged=false]";
        String[] stones = {"minecraft:terracotta", "minecraft:granite", "minecraft:packed_mud", "minecraft:brown_terracotta", "minecraft:light_gray_terracotta"};
        for (String part : new String[] {"", slab, hanging}) {
            for (String stone : stones) palette.add(TerraPrefab.state(part.isEmpty() ? stone : (stone.equals("minecraft:granite") ? stone : stone.replace("minecraft:", "ashfall_terrain:")) + part));
        }
        int steps = palette.size(); // the sand steps: broad patches of the pale stones, sand between
        for (String part : new String[] {"", slab}) for (String stone : new String[] {"ashfall_terrain:pale_rock", "minecraft:smooth_sandstone", "minecraft:sandstone"}) palette.add(TerraPrefab.state(stone + part));
        int others = palette.size();
        for (String block : new String[] {"minecraft:grass_block[snowy=false]", "minecraft:coarse_dirt", "minecraft:sand", "ashfall_terrain:dry_tuft", "minecraft:dead_bush", "minecraft:cactus[age=0]"}) palette.add(TerraPrefab.state(block));
        float[] patch = noise(6), tint = bricks(2, 5, 1, 3);
        int top = high;
        search:
        for (; top > GROUND + 1; top--) for (int c = 0; c < area; c++) if (m[c * high + top - 1] != AIR) break search;
        short[] cells = new short[area * top];
        for (int c = 0; c < area; c++) {
            for (int y = 0; y < top; y++) {
                int at = c * high + y;
                byte what = m[at];
                if (what == AIR) continue;
                int state;
                if (what <= DUSKY) {
                    state = what + half[at] * stones.length;
                } else if (what == STEP || what == HALF) {
                    float s = patch[c] + 0.8f * (tint[at] - 0.5f);
                    boolean open = what == STEP && y + 1 < high && m[at + 1] == AIR && y > 0 && m[at - 1] != AIR;
                    state = s < -0.9f && open ? others + 2 : steps + (s > 0.55f ? 0 : s > -0.35f ? 1 : 2) + (what == HALF ? 3 : 0);
                } else {
                    state = others + switch (what) {
                        case GRASS -> 0;
                        case COARSE -> 1;
                        case SAND -> 2;
                        case TUFT -> 3;
                        case BUSH -> 4;
                        default -> 5;
                    };
                }
                cells[c * top + y] = (short) state;
            }
        }
        return new TerraPrefab(name, size, top, size, GROUND, palette.toArray(BlockState[]::new), cells);
    }
}
