package novigen.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import novigen.util.NoiseGenerator;
import novigen.worldgen.NovigenColumns.Column;

/**
 * The ice of the frozen oceans (own code): broken pack ice of many kinds and sizes. Big ragged plates with open leads and pressure
 * ridges, medium floes (rounded, lumpy, a few tall blocky ones with sheer walls) and small brash chunks, each floe with its own
 * look (snow covered, bare pale ice, thin clear ice, blue ice). There are no icebergs. The ice does not stop at the biome border:
 * a smooth "ice field" value follows the climate temperature and runs on into the cold ocean next door, where first the big plates
 * round off and break up (the leads widen), then only medium floes and finally single small chunks are left and the last of them fade
 * out into the open water. Replaces the vanilla iceberg features and the flat vanilla ice sheet, which the
 * {@code novigen:no_vanilla_ice} biome modifier removes.
 *
 * <p>Everything is a pure function of the seed and the block position, written into a {@link Column} from the surface pass, so the
 * real chunks and the Noviux SeedGen LODs get exactly the same ice, and nothing depends on chunk borders.
 */
public final class NovigenIce {

    private NovigenIce() {}

    private static final BlockState PACKED = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState ICE = Blocks.ICE.defaultBlockState();
    private static final BlockState BLUE = Blocks.BLUE_ICE.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState[] SNOW = {
            null,
            Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1),
            Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2),
            Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3)
    };

    private static final int FLOE_CELL = 26;
    private static final int MID_CELL = 13;
    private static final int CHUNK_CELL = 6;

    /** Temperature at which the ice field is full strength, and the one at which the last chunk is gone (the frozen ocean starts at -0.40). */
    private static final double FIELD_FULL = -0.46;
    private static final double FIELD_NONE = -0.24;

    /** Columns that may hold ice: the frozen oceans and the cold oceans next to them (the ice field thins out there). */
    public static boolean carries(Holder<Biome> biome) {
        return biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)
                || biome.is(Biomes.COLD_OCEAN) || biome.is(Biomes.DEEP_COLD_OCEAN);
    }

    /** 0..1 how much ice the sea here wants (1 deep in the frozen ocean, fading to 0 in the cold ocean). */
    static double field(NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz) {
        double t = biomes.getClimateTemp(wx, wz);
        double f = (FIELD_NONE - t) / (FIELD_NONE - FIELD_FULL);
        // ragged: lobes and tongues of ice run out into the open water, never a clean contour
        f += 0.13 * noise.noise2(wx / 46.0f + 9.0f, wz / 46.0f - 23.0f) + 0.06 * noise.noise2(wx / 17.0f - 4.0f, wz / 17.0f + 12.0f);
        return Math.max(0.0, Math.min(1.0, f));
    }

    // ------------------------------------------------------------------ hashing

    private static long mix(long seed, int x, int z, int salt) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ (salt * 0x165667B19E3779F9L);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    private static double smooth(double t) {
        t = Math.max(0.0, Math.min(1.0, t));
        return t * t * (3.0 - 2.0 * t);
    }

    // ------------------------------------------------------------------ entry

    /**
     * Writes the ice of one water column. Does nothing when the column is not open water (shoals, islands).
     *
     * @param topY the top water block (the sea level for every ocean column)
     */
    public static void apply(Column col, NovigenBiomeSource biomes, boolean deep, int wx, int wz, int topY, int seaLevel, int minY) {
        if (topY != seaLevel || !col.get(topY).is(Blocks.WATER)) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        double f = field(biomes, noise, wx, wz);
        if (f <= 0.0) return;
        long seed = biomes.seed();
        // the floor, searched no deeper than any ice can reach (the deepest keel)
        int floor = seaLevel;
        int limit = Math.max(minY + 1, seaLevel - 12);
        while (floor > limit && col.get(floor).is(Blocks.WATER)) floor--;
        if (floor < seaLevel && col.get(floor).is(Blocks.WATER)) floor = limit; // deeper than any keel: the floor is out of reach
        if (floor >= seaLevel - 1) return; // too shallow for ice to float in

        if (plates(col, noise, seed, deep, f, wx, wz, seaLevel, floor)) return;
        if (blobs(col, noise, seed, f, wx, wz, seaLevel, floor, MID_CELL, 30, 0.7 * smooth(f / 0.85), 0.26, 0.2, true)) return;
        blobs(col, noise, seed, f, wx, wz, seaLevel, floor, CHUNK_CELL, 40, 0.62 * Math.sqrt(f), 0.2, 0.2, false);
    }

    // ------------------------------------------------------------------ writing one floe

    /**
     * @param edge   blocks to the rim of the floe (0 at the rim)
     * @param style  0 snow covered, 1 bare pale, 2 thin clear ice, 3 blue ice
     * @param thick  blocks of ice, 1..4 (without the part above the water)
     * @param top    the top block
     */
    private static void column(Column col, NoiseGenerator noise, long seed, int wx, int wz, int floor, int top, int thick, int style, double edge) {
        int bottom = Math.max(floor + 1, top - thick + 1);
        boolean thin = edge < 1.6 || thick <= 1;
        for (int y = bottom; y <= top; y++) {
            BlockState s;
            if (style == 2) {
                s = ICE;
            } else if (style == 3) {
                s = y == top && thin ? PACKED : BLUE;
            } else if (thin && y == top) {
                s = ICE;
            } else if (y == bottom && thick >= 3 && unit(mix(seed, wx, wz, y)) < 0.5) {
                s = ICE;
            } else if (style == 1 && edge > 3.0 && noise.noise2(wx / 5.0f + 30.0f, wz / 5.0f - 2.0f) > 0.25f) {
                s = BLUE;
            } else {
                s = PACKED;
            }
            col.set(y, s);
        }
        int above = top + 1;
        if (style == 0 && edge > 1.5 && thick > 1) {
            double snow = noise.noise2(wx / 14.0f + 5.0f, wz / 14.0f - 3.0f);
            if (snow > -0.3) col.set(above, SNOW[snow > 0.4 ? 2 : 1]);
        } else if (style == 1 && edge > 2.5 && noise.noise2(wx / 9.0f - 6.0f, wz / 9.0f + 1.0f) > 0.45f) {
            col.set(above, SNOW[1]);
        }
    }

    // ------------------------------------------------------------------ big plates

    /** @return true when a plate covers this column or when the column is a lead between plates (the smaller floes keep out of both) */
    private static boolean plates(Column col, NoiseGenerator noise, long seed, boolean deep, double f, int wx, int wz, int sea, int floor) {
        double presence = smooth((f - 0.35) / 0.45);
        if (presence <= 0.0) return false;
        // domain warp: the plate outlines are ragged, never straight
        double px = wx + noise.noise2(wx / 17.0f + 3.0f, wz / 17.0f - 5.0f) * 6.0 + noise.noise2(wx / 6.5f - 7.0f, wz / 6.5f + 2.0f) * 1.6;
        double pz = wz + noise.noise2(wx / 17.0f - 11.0f, wz / 17.0f + 9.0f) * 6.0 + noise.noise2(wx / 6.5f + 5.0f, wz / 6.5f - 8.0f) * 1.6;
        int cx0 = (int) Math.floor(px / FLOE_CELL);
        int cz0 = (int) Math.floor(pz / FLOE_CELL);
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        int bx = 0, bz = 0;
        double fx = 0, fz = 0;
        for (int cx = cx0 - 1; cx <= cx0 + 1; cx++) {
            for (int cz = cz0 - 1; cz <= cz0 + 1; cz++) {
                double jx = (cx + 0.12 + 0.76 * unit(mix(seed, cx, cz, 1))) * FLOE_CELL;
                double jz = (cz + 0.12 + 0.76 * unit(mix(seed, cx, cz, 2))) * FLOE_CELL;
                double d = Math.hypot(px - jx, pz - jz);
                if (d < d1) {
                    d2 = d1;
                    d1 = d;
                    bx = cx;
                    bz = cz;
                    fx = jx;
                    fz = jz;
                } else if (d < d2) {
                    d2 = d;
                }
            }
        }
        // how much of the sea is pack ice here: broad regions of dense floes and regions of open leads
        double region = 0.5 + 0.5 * noise.noise2(wx / 190.0f + 31.0f, wz / 190.0f - 17.0f);
        double coverage = (0.5 + 0.42 * region + (deep ? 0.08 : 0.0)) * presence;
        long cell = mix(seed, bx, bz, 3);
        if (unit(cell) >= coverage) return false; // an open water cell

        double edge = (d2 - d1) * 0.5; // about the distance to the next plate
        double crackNoise = 0.5 + 0.5 * noise.noise2(wx / 33.0f + 71.0f, wz / 33.0f + 13.0f);
        // the leads widen as the ice field thins, so the plates round off and break up before they vanish
        double crack = 0.35 + 1.9 * crackNoise * crackNoise + (1.0 - presence) * 7.0;
        if (edge < crack) return false; // a crack between two plates; smaller floes may drift in it
        edge -= crack;

        // thickness: thick in the middle, thinning to the rim
        int base = 2 + (int) (unit(mix(seed, bx, bz, 4)) * 2.99);
        double rimT = smooth((edge + crack) / 4.0);
        int thick = Math.max(1, (int) Math.round(base * (0.4 + 0.6 * rimT)));
        // each plate lies a little tilted, a fifth of them riding up on their neighbours
        double gx = (unit(mix(seed, bx, bz, 5)) - 0.5) * 0.14;
        double gz = (unit(mix(seed, bx, bz, 6)) - 0.5) * 0.14;
        double bias = unit(mix(seed, bx, bz, 7)) < 0.2 ? 0.9 : 0.0;
        int tilt = (int) Math.floor((px - fx) * gx + (pz - fz) * gz + bias + 0.5);
        tilt = Math.max(-1, Math.min(1, tilt));
        int top = sea + tilt;
        double sv = unit(mix(seed, bx, bz, 9));
        int style = sv < 0.5 ? 0 : sv < 0.78 ? 1 : sv < 0.9 ? 2 : 3;
        column(col, noise, seed, wx, wz, floor, top, style == 2 ? 1 : thick, style, edge + 1.0);
        int above = top + 1;
        // pressure ridge: slabs pushed up and piled where plates grind together
        double ridge = noise.noise2(wx / 9.0f - 21.0f, wz / 9.0f + 44.0f);
        if (edge < 2.0 && ridge > 0.3 && style != 2) {
            int h = 1 + (int) ((ridge - 0.3) * 4.0 + unit(mix(seed, wx, wz, 8)) * 1.5);
            h = Math.min(h, 3);
            for (int i = 0; i < h; i++) col.set(above + i, PACKED);
        }
        return true;
    }

    // ------------------------------------------------------------------ medium floes and small chunks

    /**
     * Rounded, lumpy floes of one size class, one (jittered) per grid cell where the cell is picked.
     *
     * @return true when a floe covers this column
     */
    private static boolean blobs(Column col, NoiseGenerator noise, long seed, double f, int wx, int wz, int sea, int floor,
                                 int cell, int salt, double density, double radiusBase, double radiusVar, boolean mayBeTall) {
        if (density <= 0.0) return false;
        int cx0 = Math.floorDiv(wx, cell);
        int cz0 = Math.floorDiv(wz, cell);
        double region = 0.7 + 0.3 * noise.noise2(wx / 120.0f - 5.0f + salt, wz / 120.0f + 19.0f);
        double best = 0.0;
        int bcx = 0, bcz = 0;
        double bq = 2.0, brad = 0;
        for (int cx = cx0 - 1; cx <= cx0 + 1; cx++) {
            for (int cz = cz0 - 1; cz <= cz0 + 1; cz++) {
                if (unit(mix(seed, cx, cz, salt)) >= density * region) continue;
                double ccx = (cx + 0.15 + 0.7 * unit(mix(seed, cx, cz, salt + 1))) * cell;
                double ccz = (cz + 0.15 + 0.7 * unit(mix(seed, cx, cz, salt + 2))) * cell;
                double u = unit(mix(seed, cx, cz, salt + 3));
                double radius = cell * (radiusBase + radiusVar * u * u) * (0.55 + 0.45 * f);
                if (radius < 0.9) continue;
                if (Math.abs(wx - ccx) > radius * 1.6 || Math.abs(wz - ccz) > radius * 1.6) continue;
                double angle = unit(mix(seed, cx, cz, salt + 4)) * Math.PI;
                double stretch = 0.5 + 0.5 * unit(mix(seed, cx, cz, salt + 5));
                double dx = wx - ccx, dz = wz - ccz;
                double ca = Math.cos(angle), sa = Math.sin(angle);
                double ax = (dx * ca + dz * sa) / radius;
                double az = (-dx * sa + dz * ca) / (radius * stretch);
                double q = Math.sqrt(ax * ax + az * az);
                // lumpy outline: two scales of noise pull and push the rim
                q *= 1.0 + 0.3 * noise.noise2(wx / (cell * 0.45f) + 13.0f * cx, wz / (cell * 0.45f) - 9.0f * cz)
                        + 0.1 * noise.noise2(wx / 2.6f, wz / 2.6f);
                if (q >= 1.0) continue;
                if (1.0 - q > best) {
                    best = 1.0 - q;
                    bcx = cx;
                    bcz = cz;
                    bq = q;
                    brad = radius;
                }
            }
        }
        if (best <= 0.0) return false;
        double edge = best * brad * 0.8;
        double sv = unit(mix(seed, bcx, bcz, salt + 6));
        boolean tall = mayBeTall && sv < 0.14 && f > 0.5;
        int style = tall ? 1 : sv < 0.4 ? 0 : sv < 0.65 ? 1 : sv < 0.85 ? 2 : 3;
        int thick = 1 + (int) (unit(mix(seed, bcx, bcz, salt + 7)) * 2.99 * smooth(edge / 3.0 + 0.3));
        int top = sea;
        if (tall) {
            // a blocky slab with sheer walls riding high in the water
            int rise = 1 + (int) (unit(mix(seed, bcx, bcz, salt + 8)) * 2.99);
            top = sea + rise;
            thick = rise + 2 + (int) (unit(mix(seed, bcx, bcz, salt + 9)) * 2.0);
        } else if (cell <= CHUNK_CELL) {
            thick = Math.min(thick, 2);
            if (unit(mix(seed, bcx, bcz, salt + 8)) < 0.3) top = sea + 1; // a few chunks stand up a block
        } else if (unit(mix(seed, bcx, bcz, salt + 8)) < 0.18) {
            top = sea + 1;
        }
        column(col, noise, seed, wx, wz, floor, top, style == 2 ? 1 : thick, style, edge);
        return true;
    }
}
