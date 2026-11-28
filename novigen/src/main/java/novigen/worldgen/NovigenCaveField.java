package novigen.worldgen;

import novigen.util.NoiseGenerator;

/**
 * Tectonic cave rules (MIT, Apollounknowndev) are ported here: the {@code cave_layer} term that stacks the cheese caverns into flat
 * horizontal layers, the thinner and longer noodle ridges, the depth cutoff that closes the caves under the surface, and the lava
 * tunnels along the deep floor (tectonic:lava_tunnel/ridges). The noise values are reimplemented on this mod's noise generator, not copied,
 * so the shapes follow the same idea but are not block-for-block the same as Tectonic. See docs/novigen-tectonic-credits.md.
 *
 * <p>Caves and Cliffs style underground, as a pure function of the position (no Minecraft classes, so SeedGen, the real chunks and the tests
 * share exactly one rule set): cheese caverns, spaghetti tunnels, noodle tunnels, stone pillars in the caverns, surface cave entrances
 * and aquifer fluids (dry caves, lava deep down, only occasional flooded cells).
 *
 * <p>The shapes follow vanilla's overworld noise router (1.18+): cheese is a 3D noise squashed on y (y/1.5) that carves where it is low,
 * spaghetti is the crossing of two 3D noise zero surfaces whose thickness and rarity are modulated by two more noises, noodles are the
 * same with thinner, more common tubes, and entrances are spaghetti tubes that are allowed up to the surface where an entrance noise
 * is low (the entrance noise gets more permissive towards the surface, like vanilla's {@code clamp((y+10)/40, -0.3, 0.3)} term).
 *
 * <p><b>Speed.</b> As in vanilla, the 3D noises are not read at every block: they are sampled on a world-wide lattice every {@value #CELL}
 * blocks and interpolated linearly between the samples. A noise is only sampled where a rule actually asks for it, every sample is kept for
 * the neighbouring blocks and columns, and a rule stops at the first noise that already rules a cave out. The result is a pure function of the
 * position (the order of the questions does not matter), so chunks and SeedGen agree. An instance holds those samples and is therefore
 * <em>not</em> thread safe: use one per thread ({@link NovigenBiomeSource#caveField}).
 *
 * <p>On top of that come three Tectonic-style rules (ported from the density functions of Tectonic by Apollo, MIT licence, see
 * {@code licenses/TECTONIC-MIT.txt}): caves fade in with depth under the surface following Tectonic's smooth {@code cave/depth_cutoff}
 * spline instead of a hard roof, flat layered caverns ({@code tectonic:caves}: {@code 4*cave_layer^2 + clamp(0.27 + cave_cheese) +
 * clamp(1.5 - 0.64*sloped_cheese)} below zero), and winding lava tunnels near the bottom of the world
 * ({@code tectonic:lava_tunnel/total}: a ridged 2D noise tunnel that exists between 6 and 24 blocks above the world floor).
 */
public final class NovigenCaveField {
    /** Result of {@link #fluidAt}. */
    public static final int AIR = 0, WATER = 1, LAVA = 2;

    /** Vanilla's lava aquifer level: below this the deep caves hold lava lakes. */
    public static final int LAVA_LEVEL = -54;
    /** Caves never reach closer than this to the bedrock layer. */
    public static final int FLOOR_MARGIN = 8;
    /** Solid roof every non-entrance cave keeps under the surface. */
    public static final int ROOF = 8;
    /** Lava tunnels run in this band above the world floor (Tectonic: 6 to 24 blocks above the bottom; the lowest 2 are kept for bedrock). */
    public static final int LAVA_TUNNEL_TOP = 24;

    /** How deep under the surface an entrance reaches before it hands over to the normal cave network. */
    public static final int ENTRANCE_DEPTH = 34;

    /** Tectonic's {@code depth_cutoff}: 0 up to 13 blocks under the surface, 1 from 26 blocks on, smooth in between. */
    public static float depthCutoff(int depth) {
        float u = Math.max(0f, Math.min(1f, (depth - 13) / 13f));
        return u * u * (3f - 2f * u);
    }

    /** Distance in blocks between two samples of the cave noises, on all three axes. */
    static final int CELL = 4;

    // the 3D noises, one number each: where and how finely each is read is in sample()
    private static final int ENTRANCE = 0, ENTRANCE_A = 1, ENTRANCE_B = 2, GATE = 3, RARITY = 4, THICK = 5, WIDE_A = 6, WIDE_B = 7,
            NARROW_A = 8, NARROW_B = 9, CHEESE = 10, PILLAR = 11, PILLAR_SIZE = 12, LAYER = 13, LAYER_CHEESE = 14, LAYER_PILLAR = 15,
            TOGGLE = 16, NOODLE_SIZE = 17, NOODLE_A = 18, NOODLE_B = 19, NOISES = 20;

    /** Sample levels kept per column: y from {@code LOW_LEVEL * CELL} (-256) to 511; outside it the noise is read directly. */
    private static final int LEVELS = 192, LOW_LEVEL = -64;
    /** Lattice columns kept: 8 x 8, indexed by the low bits, so the 5 x 5 of one chunk never push each other out. */
    private static final int SLOTS = 64;

    private final NoiseGenerator n;

    /** the lattice samples: per slot, per noise, per level; valid where the stamp equals the slot's */
    private final float[] lattice = new float[SLOTS * NOISES * LEVELS];
    private final int[] latticeStamps = new int[SLOTS * NOISES * LEVELS];
    private final long[] slotKeys = new long[SLOTS];
    private final int[] slotStamps = new int[SLOTS];
    /** the current column's samples, already interpolated in x and z */
    private final float[] column = new float[NOISES * LEVELS];
    private final int[] columnStamps = new int[NOISES * LEVELS];
    private int columnStamp;
    private int columnX, columnZ, gridX, gridZ;
    private float fracX, fracZ;

    // the 2D noises of the lava tunnels and the lava fields are the same for every y of a column
    private boolean hasTunnel, hasLava;
    private int tunnelX, tunnelZ, lavaX, lavaZ;
    private float tunnelOff, tunnelOff4, tunnelRidge, lavaNoise;

    public NovigenCaveField(NoiseGenerator n) {
        this.n = n;
    }

    /** The noise generator this field reads. */
    NoiseGenerator noise() {
        return this.n;
    }

    private float s(float x, float y, float z, float ox, float oy, float oz) {
        return n.noise3(x + ox, y + oy, z + oz);
    }

    private float tubeA(int x, int y, int z, float scale, float offset) {
        return s(x * scale, y * scale, z * scale, offset, 7.1f, -offset);
    }

    private float tubeB(int x, int y, int z, float scale, float offset) {
        return s(x * scale, y * scale, z * scale, offset, -33.3f, offset * 0.5f);
    }

    /** One of the 3D noises at a block position: the scale and offset of every rule. */
    private float sample(int noise, int x, int y, int z) {
        switch (noise) {
            case ENTRANCE: return s(x * 0.75f / 64f, y * 0.5f / 64f, z * 0.75f / 64f, 311.7f, 12.3f, -204.1f);
            case ENTRANCE_A: return tubeA(x, y, z, 1f / 26f, 91.3f);
            case ENTRANCE_B: return tubeB(x, y, z, 1f / 26f, -57.7f);
            case GATE: return s(x / 240f, y / 160f, z / 240f, -61f, 28f, 404f);
            case RARITY: return s(x / 220f, y / 220f, z / 220f, 500.5f, 40f, 17f);
            case THICK: return s(x / 80f, y / 90f, z / 90f, -88f, 5f, 321f);
            case WIDE_A: return tubeA(x, y, z, 1f / 44f, 17.9f);
            case WIDE_B: return tubeB(x, y, z, 1f / 44f, 130.2f);
            case NARROW_A: return tubeA(x, y, z, 1f / 32f, 17.9f);
            case NARROW_B: return tubeB(x, y, z, 1f / 32f, 130.2f);
            case CHEESE: return s(x / 80f, y / 90f, z / 80f, -300f, 9f, 77f);
            case PILLAR: return s(x / 24f, y / 60f, z / 24f, 40f, -9f, 810f);
            case PILLAR_SIZE: return s(x / 70f, y / 70f, z / 70f, 12f, 66f, -400f);
            case LAYER: return s(x / 190f, y / 30f, z / 190f, 150f, -71f, 9.5f);
            case LAYER_CHEESE: return s(x / 110f, y / 74f, z / 110f, 61f, 5.5f, -33f);
            case LAYER_PILLAR: return s(x / 14f, y / 60f, z / 14f, 40f, -9f, 810f);
            case TOGGLE: return s(x / 80f, y / 80f, z / 80f, 7.7f, 61f, -122f);
            case NOODLE_SIZE: return s(x / 60f, y / 60f, z / 60f, 202f, 3f, 99f);
            case NOODLE_A: return tubeA(x, y, z, 1f / 52f, 211.1f);
            case NOODLE_B: return tubeB(x, y, z, 1f / 52f, -145.3f);
            default: throw new IllegalArgumentException("noise " + noise);
        }
    }

    private void moveTo(int x, int z) {
        if (this.columnStamp != 0 && x == this.columnX && z == this.columnZ) return;
        this.columnX = x;
        this.columnZ = z;
        this.gridX = Math.floorDiv(x, CELL);
        this.gridZ = Math.floorDiv(z, CELL);
        this.fracX = (x - this.gridX * CELL) / (float) CELL;
        this.fracZ = (z - this.gridZ * CELL) / (float) CELL;
        this.columnStamp++;
    }

    /** A noise on the lattice column (gx, gz) at a level inside the kept range. */
    private float point(int noise, int gx, int gz, int level) {
        int slot = ((gx & 7) << 3) | (gz & 7);
        long key = ((long) gx << 32) ^ (gz & 0xFFFFFFFFL);
        if (this.slotStamps[slot] == 0 || this.slotKeys[slot] != key) {
            this.slotKeys[slot] = key;
            this.slotStamps[slot]++;
        }
        int i = (slot * NOISES + noise) * LEVELS + level - LOW_LEVEL;
        if (this.latticeStamps[i] != this.slotStamps[slot]) {
            this.lattice[i] = sample(noise, gx * CELL, level * CELL, gz * CELL);
            this.latticeStamps[i] = this.slotStamps[slot];
        }
        return this.lattice[i];
    }

    /** A noise in the current column at a lattice level: interpolated between the (up to four) lattice columns around it. */
    private float level(int noise, int level) {
        if (level < LOW_LEVEL || level >= LOW_LEVEL + LEVELS) return interpolate(noise, level, false);
        int i = noise * LEVELS + level - LOW_LEVEL;
        if (this.columnStamps[i] != this.columnStamp) {
            this.column[i] = interpolate(noise, level, true);
            this.columnStamps[i] = this.columnStamp;
        }
        return this.column[i];
    }

    private float interpolate(int noise, int level, boolean kept) {
        // a corner with no weight is not read at all: a column on the lattice (every coarse LOD column) costs one sample per level
        float near = alongX(noise, this.gridZ, level, kept);
        if (this.fracZ == 0f) return near;
        float far = alongX(noise, this.gridZ + 1, level, kept);
        return near + (far - near) * this.fracZ;
    }

    private float alongX(int noise, int gz, int level, boolean kept) {
        float a = corner(noise, this.gridX, gz, level, kept);
        if (this.fracX == 0f) return a;
        float b = corner(noise, this.gridX + 1, gz, level, kept);
        return a + (b - a) * this.fracX;
    }

    private float corner(int noise, int gx, int gz, int level, boolean kept) {
        return kept ? point(noise, gx, gz, level) : sample(noise, gx * CELL, level * CELL, gz * CELL);
    }

    /** A noise at a height of the current column. */
    private float at(int noise, int y) {
        int level = Math.floorDiv(y, CELL);
        float low = level(noise, level);
        int step = y - level * CELL;
        if (step == 0) return low;
        return low + (level(noise, level + 1) - low) * (step / (float) CELL);
    }

    /** Surface entrance noise at a block: low values open an entrance. Public so tests can count entrances. */
    public float entranceNoise(int x, int y, int z) {
        moveTo(x, z);
        return at(ENTRANCE, y);
    }

    /** Vanilla's entrance threshold: the noise must be under this, and the threshold rises towards the surface. */
    private static float entranceThreshold(int y) {
        float g = Math.max(-0.3f, Math.min(0.3f, (y + 10) / 40f));
        return -0.38f + 0.12f * g; // about 5% of the near-surface volume, a bit more higher up
    }

    /** Whether both noises of a tube are within its thickness at this height (the second is only read when the first is). */
    private boolean inTube(int noiseA, int noiseB, int y, float thickness) {
        if (thickness <= 0f) return false;
        return Math.abs(at(noiseA, y)) < thickness && Math.abs(at(noiseB, y)) < thickness;
    }

    /**
     * True when the block is cave air. {@code surfaceY} is the solid ground height of the column (no water, no structure blend).
     * Entrances may reach the surface; every other cave keeps {@link #ROOF} blocks of roof.
     */
    public boolean isCave(int x, int y, int z, int surfaceY, int minY) {
        if (y < minY + FLOOR_MARGIN || y > surfaceY) return false;
        int depth = surfaceY - y;
        if (isLavaTunnel(x, y, z, minY)) return true;
        moveTo(x, z);
        if (depth <= ENTRANCE_DEPTH && entrance(y)) return true;
        if (depth < ROOF) return false;
        // roof taper: caves thin out in the last blocks under the roof
        // (Tectonic's depth_cutoff spline instead of a linear taper: caves fade in smoothly between 13 and 26 blocks under the surface)
        float taper = (1f - depthCutoff(depth)) * 0.22f;
        return cheese(y, taper) || spaghetti(y, taper) || layered(y, depth) || noodle(y, depth, minY, taper);
    }

    /** Entrances: spaghetti tubes opened up towards the surface. */
    private boolean entrance(int y) {
        float e = at(ENTRANCE, y);
        float thr = entranceThreshold(y);
        if (e >= thr) return false;
        // the further the entrance noise is under the threshold, the fatter the tube
        float fat = Math.min(0.12f, (thr - e) * 0.9f);
        return inTube(ENTRANCE_A, ENTRANCE_B, y, 0.07f + fat);
    }

    /**
     * Spaghetti 3D: two crossing noise zero surfaces; rarity and thickness are modulated. Big tunnel systems: low-frequency tubes (wide), only
     * where a gate noise allows, so the caves are not a dense net of small tunnels.
     */
    private boolean spaghetti(int y, float taper) {
        if (at(GATE, y) <= -0.15f) return false;
        float thickness = 0.045f + 0.055f * (at(THICK, y) * 0.5f + 0.5f) - taper;
        if (thickness <= 0f) return false;
        boolean wide = at(RARITY, y) > 0.1f;
        return inTube(wide ? WIDE_A : NARROW_A, wide ? WIDE_B : NARROW_B, y, thickness);
    }

    /** Cheese caverns: low values of a y-squashed 3D noise, bigger with depth, pillars left standing. */
    private boolean cheese(int y, float taper) {
        float deep = Math.max(0f, Math.min(1f, (40 - y) / 100f)); // wider caverns lower down
        if (at(CHEESE, y) >= -0.46f - 0.05f * deep + taper * 2.0f) return false;
        float pillar = at(PILLAR, y);
        if (pillar <= 0.33f) return true; // below the lowest limit a pillar can have (the size noise stays under 1)
        return pillar <= 0.58f - 0.25f * Math.max(0f, at(PILLAR_SIZE, y));
    }

    /** Tectonic layered caverns: flat sheets of cheese cave stacked in y (cave_layer has a y scale of 8). */
    private boolean layered(int y, int depth) {
        if (depth < ROOF + 6) return false;
        float sloped = 0.12f * depth; // stand-in for Tectonic's sloped_cheese: grows with depth under the surface
        float roofTerm = Math.max(0f, Math.min(0.5f, 1.5f - 0.64f * sloped));
        float base = Math.max(-1f, Math.min(1f, 0.46f + at(LAYER_CHEESE, y)));
        if (base + roofTerm >= 0f) return false; // the layer term only adds, so nothing can bring this below zero
        float layer = at(LAYER, y);
        return 4f * layer * layer + base + roofTerm < 0f && at(LAYER_PILLAR, y) < 0.6f;
    }

    /** Noodles: thin, common tubes, only where the noodle toggle noise is positive. */
    private boolean noodle(int y, int depth, int minY, float taper) {
        if (y <= minY + 30 || depth <= ROOF + 4) return false;
        if (at(TOGGLE, y) <= 0.15f) return false;
        // Tectonic noodle ridges: both ridge noises at 2.667x the base noise, about 1/48 per block
        float thickness = 0.03f + 0.03f * (at(NOODLE_SIZE, y) * 0.5f + 0.5f) - taper * 0.5f;
        return inTube(NOODLE_A, NOODLE_B, y, thickness);
    }

    /**
     * Tectonic's lava tunnels ({@code tectonic:lava_tunnel/total}): a ridged 2D noise ({@code 8*|ridge noise|} with domain shifts of 24 blocks)
     * is negative along thin winding bands, and carves a tunnel between 6 and 24 blocks above the world floor, widest around 12 above it.
     * It is a function of x/z and the height above the floor only, so the tunnels are vertical-walled snake channels. The lava that
     * fills them below {@link #LAVA_LEVEL} comes from {@link #fluidAt}.
     */
    public boolean isLavaTunnel(int x, int y, int z, int minY) {
        int a = y - minY; // Tectonic's above_bottom_y
        if (a <= 6 || a >= 24) return false;
        float w;
        if (a <= 12) { float u = (a - 6) / 6f; w = u * u * (3f - 2f * u); }
        else if (a <= 18) { float u = (a - 12) / 6f; w = 1f - 0.8f * (u * u * (3f - 2f * u)); }
        else { float u = (a - 18) / 6f; w = 0.2f * (1f - u * u * (3f - 2f * u)); }
        if (!this.hasTunnel || x != this.tunnelX || z != this.tunnelZ) {
            this.tunnelOff = n.noise2(x / 256f + 13.7f, z / 256f - 41.9f);
            this.tunnelOff4 = n.noise2(x / 64f - 7.3f, z / 64f + 88.1f);
            float shiftX = 24f * n.noise2(x / 16f + 3.3f, z / 16f + 71.7f);
            float shiftZ = 24f * n.noise2(x / 16f - 29.1f, z / 16f + 5.9f);
            this.tunnelRidge = n.noise2((x + shiftX) / 128f + 500f, (z + shiftZ) / 128f - 250f);
            this.tunnelX = x;
            this.tunnelZ = z;
            this.hasTunnel = true;
        }
        float off = this.tunnelOff, off4 = this.tunnelOff4, ridgeN = this.tunnelRidge;
        // floor term: 0.5 at 4 above the world floor, 0 from 16 on
        float floorSpline = a >= 16 ? 0f : Math.min(0.5f, 0.5f - 0.044f * (a - 4));
        float ridges = -0.3f + 0.5f * off + floorSpline * (0.8f + off4) + 8f * Math.abs(ridgeN);
        return w * ridges < -0.004f;
    }

    /**
     * What fills a cave block. The fluid depends only on the column (never on a y cell), so a fluid always fills a cave from its floor up to a
     * level and can never float over air: below {@link #LAVA_LEVEL} lava fills the cave floors in wide lava fields (a 2D noise), and above it
     * about one 48x48 area in eight is flooded up to a waterline (between y=-50 and y=40) that is the same over the whole area. Everything else
     * stays dry, so inland caves are never flooded to the sea level.
     */
    public int fluidAt(int x, int y, int z, long seed) {
        int cx = Math.floorDiv(x, 48);
        int cz = Math.floorDiv(z, 48);
        long h = seed ^ ((long) cx * 341873128712L) ^ ((long) cz * 132897987541L);
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        if (Math.floorMod(h, 8L) == 0L) {
            int level = -50 + (int) (((h * 0xBF58476D1CE4E5B9L) >>> 33) % 91L);
            return y <= level ? WATER : AIR; // flooded all the way down to the cave floor, even below the lava level
        }
        if (y <= LAVA_LEVEL) {
            if (!this.hasLava || x != this.lavaX || z != this.lavaZ) {
                this.lavaNoise = s(x / 46f, 0.5f, z / 46f, -910f, 3f, 14f);
                this.lavaX = x;
                this.lavaZ = z;
                this.hasLava = true;
            }
            return this.lavaNoise > 0.12f ? LAVA : AIR;
        }
        return AIR;
    }
}
