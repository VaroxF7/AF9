package novigen.worldgen;

import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import novigen.util.NoiseGenerator;

/**
 * Vanilla 1.18+ (Caves and Cliffs) caves: the same noises, the same formulas, the same constants as the overworld noise router of Minecraft
 * 1.20.1, so the caves have vanilla's sizes and shapes: cheese caverns ({@code cave_cheese} plus the flat {@code cave_layer} term), spaghetti
 * tunnels (2D and 3D), surface entrances, stone pillars and noodle tunnels. The noises are vanilla's own {@link NormalNoise} objects, created
 * the way vanilla's {@code RandomState} creates them (positional random of the world seed, forked by the noise's name), so a world with the
 * same seed gets vanilla's cave noise field.
 *
 * <p>What is NOT vanilla: vanilla's {@code sloped_cheese} (its terrain density) does not exist here, Novigen has its own terrain. Its role in the
 * caves (caves fade out towards the surface and only entrances reach it) is played by {@code 0.12 * depth below the surface}, which is vanilla's
 * terrain density growth per block under the surface. The cave floor slide of vanilla is applied from the bottom of this world instead of
 * y=-64, and vanilla's aquifers are replaced by {@link #fluidAt} (dry caves, lava deep down, some flooded areas). There are no lava tunnels
 * and no layered Tectonic caverns any more: vanilla has neither. The one Tectonic knob kept is the cavern bonus
 * ({@code NovigenConfig.caveCavernBonus}, default 0.1, 0 = vanilla): it widens the cheese caverns.
 *
 * <p>As in vanilla, the density is not computed at every block: each noise term is sampled on a lattice of cells of 4 x 8 x 4 blocks (vanilla's
 * cell size for this noise settings) and interpolated linearly. The result is a pure function of the position and the surface height of the
 * column, so chunks and SeedGen agree. An instance holds its samples and is therefore <em>not</em> thread safe: use one per thread
 * ({@link NovigenBiomeSource#caveField}); the noise objects themselves are shared.
 */
public final class NovigenCaveField {
    /** Result of {@link #fluidAt}. */
    public static final int AIR = 0, WATER = 1, LAVA = 2;

    /** Vanilla's lava aquifer level: below this the deep caves hold lava lakes. */
    public static final int LAVA_LEVEL = -54;
    /** Lava where the 2D lava noise is above this; the rock rim ({@link #isFluidDam}) is the band of this width just below it. */
    static final float LAVA_THRESHOLD = 0.12f, LAVA_RIM = 0.10f;
    private static final int NO_WATER = Integer.MIN_VALUE;
    /** Solid roof assumed by structure code that builds under the ground (vanilla keeps none: its entrances reach the surface). */
    public static final int ROOF = 8;
    /** Caves never reach closer than this to the bedrock layer. */
    public static final int FLOOR_MARGIN = 8;

    /** How deep under the surface SeedGen reproduces the caves (the LODs show the entrances); the real chunks carve everything. */
    public static final int ENTRANCE_DEPTH = 34;

    /** Vanilla's terrain density grows by about this much per block under the surface (stand-in for {@code sloped_cheese}). */
    static final float DENSITY_PER_BLOCK = 0.12f;

    /** Cell size of the sampling lattice: vanilla's 4 (x, z) and 8 (y). */
    static final int CELL = 4, CELL_Y = 8;

    // ---- the vanilla cave noises, shared by every field of a seed
    private static final class CaveNoises {
        final NormalNoise layer, cheese, entrance, pillar, pillarRareness, pillarThickness, noodle, noodleThickness, noodleRidgeA, noodleRidgeB,
                spaghetti2d, spaghetti2dElevation, spaghetti2dModulator, spaghetti2dThickness, spaghetti3d1, spaghetti3d2, spaghetti3dRarity,
                spaghetti3dThickness, spaghettiRoughness, spaghettiRoughnessModulator;

        CaveNoises(long seed) {
            PositionalRandomFactory random = new XoroshiroRandomSource(seed).forkPositional();
            layer = make(random, "cave_layer", -8, 1.0);
            cheese = make(random, "cave_cheese", -8, 0.5, 1.0, 2.0, 1.0, 2.0, 1.0, 0.0, 2.0, 0.0);
            entrance = make(random, "cave_entrance", -7, 0.4, 0.5, 1.0);
            pillar = make(random, "pillar", -7, 1.0, 1.0);
            pillarRareness = make(random, "pillar_rareness", -8, 1.0);
            pillarThickness = make(random, "pillar_thickness", -8, 1.0);
            noodle = make(random, "noodle", -8, 1.0);
            noodleThickness = make(random, "noodle_thickness", -8, 1.0);
            noodleRidgeA = make(random, "noodle_ridge_a", -7, 1.0);
            noodleRidgeB = make(random, "noodle_ridge_b", -7, 1.0);
            spaghetti2d = make(random, "spaghetti_2d", -7, 1.0);
            spaghetti2dElevation = make(random, "spaghetti_2d_elevation", -8, 1.0);
            spaghetti2dModulator = make(random, "spaghetti_2d_modulator", -11, 1.0);
            spaghetti2dThickness = make(random, "spaghetti_2d_thickness", -11, 1.0);
            spaghetti3d1 = make(random, "spaghetti_3d_1", -7, 1.0);
            spaghetti3d2 = make(random, "spaghetti_3d_2", -7, 1.0);
            spaghetti3dRarity = make(random, "spaghetti_3d_rarity", -11, 1.0);
            spaghetti3dThickness = make(random, "spaghetti_3d_thickness", -8, 1.0);
            spaghettiRoughness = make(random, "spaghetti_roughness", -5, 1.0);
            spaghettiRoughnessModulator = make(random, "spaghetti_roughness_modulator", -8, 1.0);
        }

        private static NormalNoise make(PositionalRandomFactory random, String name, int firstOctave, double first, double... more) {
            RandomSource source = random.fromHashOf("minecraft:" + name);
            return NormalNoise.create(source, new NormalNoise.NoiseParameters(firstOctave, first, more));
        }
    }

    private static final ConcurrentHashMap<Long, CaveNoises> NOISES_BY_SEED = new ConcurrentHashMap<>();

    private static CaveNoises noisesOf(long seed) {
        CaveNoises c = NOISES_BY_SEED.get(seed);
        if (c == null) {
            if (NOISES_BY_SEED.size() > 4) NOISES_BY_SEED.clear();
            c = NOISES_BY_SEED.computeIfAbsent(seed, CaveNoises::new);
        }
        return c;
    }

    // ---- the terms sampled on the lattice, one number each
    private static final int LAYER = 0, CHEESE = 1, ENTRANCES = 2, SPAGHETTI_2D = 3, PILLARS = 4, NOODLE_TOGGLE = 5, NOODLE_THICK = 6,
            NOODLE_RIDGE_A = 7, NOODLE_RIDGE_B = 8, TERMS = 9;

    /** Sample levels kept per column: y from {@code LOW_LEVEL * CELL_Y} (-256) to 511; outside it the terms are computed directly. */
    private static final int LEVELS = 96, LOW_LEVEL = -32;
    /** Lattice columns kept: 8 x 8, indexed by the low bits, so the 5 x 5 of one chunk never push each other out. */
    private static final int SLOTS = 64;

    private final NoiseGenerator n;
    private final long seed;
    private final CaveNoises c;

    /** the lattice samples: per slot, per term, per level; valid where the stamp equals the slot's */
    private final float[] lattice = new float[SLOTS * TERMS * LEVELS];
    private final int[] latticeStamps = new int[SLOTS * TERMS * LEVELS];
    private final long[] slotKeys = new long[SLOTS];
    private final int[] slotStamps = new int[SLOTS];
    /** the current column's samples, already interpolated in x and z */
    private final float[] column = new float[TERMS * LEVELS];
    private final int[] columnStamps = new int[TERMS * LEVELS];
    private int columnStamp;
    private int columnX, columnZ, gridX, gridZ;
    private float fracX, fracZ;

    private boolean hasLava;
    private int lavaX, lavaZ;
    private float lavaNoise;

    /** A field with the cave noises of seed 0 (tests). */
    public NovigenCaveField(NoiseGenerator n) {
        this(n, 0L);
    }

    public NovigenCaveField(NoiseGenerator n, long seed) {
        this.n = n;
        this.seed = seed;
        this.c = noisesOf(seed);
    }

    /** The world seed of the cave noises. */
    long seed() {
        return this.seed;
    }

    /** The noise generator this field reads (for the aquifer fluids). */
    NoiseGenerator noise() {
        return this.n;
    }

    // ---- vanilla's density functions of the caves (data/minecraft/worldgen/density_function/overworld/caves/*), as plain methods

    /** Vanilla's {@code weird_scaled_sampler}: rarity-mapped scale, {@code k * |noise(x/k, y/k, z/k)|}. */
    private static double weird(double rarity, NormalNoise noise, double x, double y, double z, boolean type2) {
        double k;
        if (type2) {
            k = rarity < -0.75 ? 0.5 : rarity < -0.5 ? 0.75 : rarity < 0.5 ? 1.0 : rarity < 0.75 ? 2.0 : 3.0;
        } else {
            k = rarity < -0.5 ? 0.75 : rarity < 0.0 ? 1.0 : rarity < 0.5 ? 1.5 : 2.0;
        }
        return k * Math.abs(noise.getValue(x / k, y / k, z / k));
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** One term at a block position (a lattice point). */
    private float sample(int term, int x, int y, int z, int minY) {
        switch (term) {
            case LAYER: {
                double v = c.layer.getValue(x, y * 8.0, z);
                return (float) (4.0 * v * v);
            }
            case CHEESE:
                return (float) clamp(0.27 + c.cheese.getValue(x, y * (2.0 / 3.0), z), -1.0, 1.0);
            case ENTRANCES:
                return (float) entrances(x, y, z);
            case SPAGHETTI_2D:
                return (float) (spaghetti2d(x, y, z) + roughness(x, y, z));
            case PILLARS: {
                double v = (2.0 * c.pillar.getValue(x * 25.0, y * 0.3, z * 25.0) - 1.0 - c.pillarRareness.getValue(x, y, z));
                double w = 0.55 + 0.55 * c.pillarThickness.getValue(x, y, z);
                double p = v * w * w * w;
                return (float) p; // the cut-off below 0.03 is applied after the interpolation (a -1e6 sample would wipe out the pillars between samples)
            }
            case NOODLE_TOGGLE:
                return inNoodleRange(y, minY) ? (float) c.noodle.getValue(x, y, z) : -1f;
            case NOODLE_THICK:
                return inNoodleRange(y, minY) ? (float) (-0.075 - 0.025 * c.noodleThickness.getValue(x, y, z)) : 0f;
            case NOODLE_RIDGE_A:
                return inNoodleRange(y, minY) ? (float) c.noodleRidgeA.getValue(x * (8.0 / 3.0), y * (8.0 / 3.0), z * (8.0 / 3.0)) : 0f;
            case NOODLE_RIDGE_B:
                return inNoodleRange(y, minY) ? (float) c.noodleRidgeB.getValue(x * (8.0 / 3.0), y * (8.0 / 3.0), z * (8.0 / 3.0)) : 0f;
            default:
                throw new IllegalArgumentException("term " + term);
        }
    }

    /** Vanilla's noodles exist from y=-60 (4 above the bottom) up to 320. */
    private static boolean inNoodleRange(int y, int minY) {
        return y >= minY + 4 && y < 321;
    }

    private double roughness(int x, int y, int z) {
        return (-0.05 - 0.05 * c.spaghettiRoughnessModulator.getValue(x, y, z)) * (-0.4 + Math.abs(c.spaghettiRoughness.getValue(x, y, z)));
    }

    private double entrances(int x, int y, int z) {
        double g = clamp((y + 10) / 40.0, 0.0, 1.0); // grad(-10 -> 30: 0.3 -> 0)
        double e1 = 0.37 + c.entrance.getValue(x * 0.75, y * 0.5, z * 0.75) + 0.3 * (1.0 - g);
        double rarity = c.spaghetti3dRarity.getValue(x * 2.0, y, z * 2.0);
        double tubes = Math.max(weird(rarity, c.spaghetti3d1, x, y, z, false), weird(rarity, c.spaghetti3d2, x, y, z, false));
        double e2 = roughness(x, y, z) + clamp(tubes - 0.0765 - 0.011499999999999996 * c.spaghetti3dThickness.getValue(x, y, z), -1.0, 1.0);
        return Math.min(e1, e2);
    }

    private double spaghetti2d(int x, int y, int z) {
        double t = -0.95 - 0.35000000000000003 * c.spaghetti2dThickness.getValue(x * 2.0, y, z * 2.0);
        double w = weird(c.spaghetti2dModulator.getValue(x * 2.0, y, z * 2.0), c.spaghetti2d, x, y, z, true);
        double elev = 8.0 * c.spaghetti2dElevation.getValue(x, 0.0, z) + (8.0 - 48.0 * clamp((y + 64) / 384.0, 0.0, 1.0)); // grad(-64 -> 320: 8 -> -40)
        double b = Math.abs(elev) + t;
        return clamp(Math.max(w + 0.083 * t, b * b * b), -1.0, 1.0);
    }

    private float s(float x, float y, float z, float ox, float oy, float oz) {
        return n.noise3(x + ox, y + oy, z + oz);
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

    private int minY;

    /** A term on the lattice column (gx, gz) at a level inside the kept range. */
    private float point(int term, int gx, int gz, int level) {
        int slot = ((gx & 7) << 3) | (gz & 7);
        long key = ((long) gx << 32) ^ (gz & 0xFFFFFFFFL);
        if (this.slotStamps[slot] == 0 || this.slotKeys[slot] != key) {
            this.slotKeys[slot] = key;
            this.slotStamps[slot]++;
        }
        int i = (slot * TERMS + term) * LEVELS + level - LOW_LEVEL;
        if (this.latticeStamps[i] != this.slotStamps[slot]) {
            this.lattice[i] = sample(term, gx * CELL, level * CELL_Y, gz * CELL, this.minY);
            this.latticeStamps[i] = this.slotStamps[slot];
        }
        return this.lattice[i];
    }

    /** A term in the current column at a lattice level: interpolated between the (up to four) lattice columns around it. */
    private float level(int term, int level) {
        if (level < LOW_LEVEL || level >= LOW_LEVEL + LEVELS) return interpolate(term, level, false);
        int i = term * LEVELS + level - LOW_LEVEL;
        if (this.columnStamps[i] != this.columnStamp) {
            this.column[i] = interpolate(term, level, true);
            this.columnStamps[i] = this.columnStamp;
        }
        return this.column[i];
    }

    private float interpolate(int term, int level, boolean kept) {
        float near = alongX(term, this.gridZ, level, kept);
        if (this.fracZ == 0f) return near;
        float far = alongX(term, this.gridZ + 1, level, kept);
        return near + (far - near) * this.fracZ;
    }

    private float alongX(int term, int gz, int level, boolean kept) {
        float a = corner(term, this.gridX, gz, level, kept);
        if (this.fracX == 0f) return a;
        float b = corner(term, this.gridX + 1, gz, level, kept);
        return a + (b - a) * this.fracX;
    }

    private float corner(int term, int gx, int gz, int level, boolean kept) {
        return kept ? point(term, gx, gz, level) : sample(term, gx * CELL, level * CELL_Y, gz * CELL, this.minY);
    }

    /** A term at a height of the current column. */
    private float at(int term, int y) {
        int level = Math.floorDiv(y, CELL_Y);
        float low = level(term, level);
        int step = y - level * CELL_Y;
        if (step == 0) return low;
        return low + (level(term, level + 1) - low) * (step / (float) CELL_Y);
    }

    /** Surface entrance term at a block (vanilla's {@code entrances}): negative where an entrance tunnel is. Public so tests can count entrances. */
    public float entranceNoise(int x, int y, int z) {
        moveTo(x, z);
        return at(ENTRANCES, y);
    }

    /**
     * True when the block is cave air. {@code surfaceY} is the solid ground height of the column (no water, no structure blend).
     * This is vanilla's {@code final_density < 0} under the surface: {@code underground = max(min(cheese caves, entrances, spaghetti 2D +
     * roughness), pillars)}, where within about 13 blocks of the surface only the entrances count ({@code min(sloped_cheese, 5 * entrances)}),
     * plus the noodles.
     */
    public boolean isCave(int x, int y, int z, int surfaceY, int minY) {
        if (y < minY + FLOOR_MARGIN || y > surfaceY) return false;
        if (this.minY != minY) { // the lattice terms of the noodles depend on the world floor: start over
            this.minY = minY;
            java.util.Arrays.fill(this.slotStamps, 0);
            java.util.Arrays.fill(this.latticeStamps, 0);
            java.util.Arrays.fill(this.slotKeys, 0L);
            this.columnStamp = 0;
            java.util.Arrays.fill(this.columnStamps, 0);
        }
        moveTo(x, z);
        float sloped = DENSITY_PER_BLOCK * (surfaceY - y); // stand-in for vanilla's sloped_cheese
        float entrances = at(ENTRANCES, y);
        float d;
        if (sloped < 1.5625f) {
            d = Math.min(sloped, 5f * entrances);
        } else {
            float cheese = at(LAYER, y) + at(CHEESE, y) + (float) clamp(1.5 - 0.64 * sloped, 0.0, 0.5) - novigen.config.NovigenConfig.caveCavernBonus;
            float under = Math.min(Math.min(cheese, entrances), at(SPAGHETTI_2D, y));
            float pillars = at(PILLARS, y);
            d = Math.max(under, pillars < 0.03f ? -1.0e6f : pillars);
        }
        // vanilla slides the density to solid over the lowest 24 blocks of the world (-64 to -40): here from the bottom of this world
        float slide = Math.max(0f, Math.min(1f, (y - minY) / 24f));
        float density = 0.1171875f + slide * (-0.1171875f + d);
        if (density < 0f) return true;
        // noodles: where the toggle is not negative, thin ridged tubes
        if (y >= minY + 4 && y < 321 && at(NOODLE_TOGGLE, y) >= 0f) {
            float noodle = at(NOODLE_THICK, y) + 1.5f * Math.max(Math.abs(at(NOODLE_RIDGE_A, y)), Math.abs(at(NOODLE_RIDGE_B, y)));
            return noodle < 0f;
        }
        return false;
    }

    /**
     * What fills a cave block. The fluid depends only on the column (never on a y cell), so a fluid always fills a cave from its floor up to a
     * level and can never float over air: below {@link #LAVA_LEVEL} lava fills the cave floors in wide lava fields (a 2D noise), and above it
     * about one 48x48 area in eight is flooded up to a waterline (between y=-50 and y=40) that is the same over the whole area. Everything else
     * stays dry, so inland caves are never flooded to the sea level.
     */
    public int fluidAt(int x, int y, int z, long seed) {
        int level = waterLevel(Math.floorDiv(x, 48), Math.floorDiv(z, 48), seed);
        if (level != NO_WATER) {
            return y <= level ? WATER : AIR; // flooded all the way down to the cave floor, even below the lava level
        }
        if (y <= LAVA_LEVEL) {
            return lavaNoiseAt(x, z) > LAVA_THRESHOLD ? LAVA : AIR;
        }
        return AIR;
    }

    /**
     * True where a cave block must stay solid so that a fluid has a wall instead of an open side. {@link #fluidAt} decides per column, so
     * where a lava field (or a flooded 48x48 area) ends in the middle of an open cave, the fluid would stand as a bare vertical sheet of
     * lava or water next to air. Those blocks are kept as rock: a rim just outside every lava field (up to the lava level), and the edge
     * column of a flooded area wherever the neighbouring area is lower. Only meaningful where cave fluids are generated.
     */
    public boolean isFluidDam(int x, int y, int z, long seed) {
        int cx = Math.floorDiv(x, 48);
        int cz = Math.floorDiv(z, 48);
        int level = waterLevel(cx, cz, seed);
        if (level == NO_WATER) {
            return y <= LAVA_LEVEL && lavaNoiseAt(x, z) > LAVA_THRESHOLD - LAVA_RIM && lavaNoiseAt(x, z) <= LAVA_THRESHOLD;
        }
        if (y > level) return false;
        int lx = x - cx * 48;
        int lz = z - cz * 48;
        return (lx == 0 && lowerNeighbour(cx - 1, cz, seed, y))
                || (lx == 47 && lowerNeighbour(cx + 1, cz, seed, y))
                || (lz == 0 && lowerNeighbour(cx, cz - 1, seed, y))
                || (lz == 47 && lowerNeighbour(cx, cz + 1, seed, y));
    }

    private boolean lowerNeighbour(int cx, int cz, long seed, int y) {
        int level = waterLevel(cx, cz, seed);
        return level == NO_WATER || y > level;
    }

    /** The waterline of the 48x48 area (cx, cz), or {@link #NO_WATER} when it is dry. */
    private static int waterLevel(int cx, int cz, long seed) {
        long h = seed ^ ((long) cx * 341873128712L) ^ ((long) cz * 132897987541L);
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        if (Math.floorMod(h, 8L) != 0L) return NO_WATER;
        return -50 + (int) (((h * 0xBF58476D1CE4E5B9L) >>> 33) % 91L);
    }

    private float lavaNoiseAt(int x, int z) {
        if (!this.hasLava || x != this.lavaX || z != this.lavaZ) {
            this.lavaNoise = s(x / 46f, 0.5f, z / 46f, -910f, 3f, 14f);
            this.lavaX = x;
            this.lavaZ = z;
            this.hasLava = true;
        }
        return this.lavaNoise;
    }
}
