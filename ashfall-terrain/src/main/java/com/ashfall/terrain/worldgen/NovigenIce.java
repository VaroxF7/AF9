package com.ashfall.terrain.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.AshfallColumns.Column;

/**
 * The ice of the frozen oceans (own code): broken pack ice floes with open cracks and leads between them, pressure ridges where
 * the plates push together, and sparse, irregular icebergs (flat topped tabular bergs, domes and jagged pinnacled ones) with a deep
 * keel, a blue waterline and a snow cap. Replaces the vanilla iceberg features and the flat vanilla ice sheet, which the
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
    private static final int BERG_CELL = 84;

    public static boolean carries(Holder<Biome> biome) {
        return biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN);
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
    public static void apply(Column col, AshfallBiomeSource biomes, boolean deep, int wx, int wz, int topY, int seaLevel, int minY) {
        if (topY != seaLevel || !col.get(topY).is(Blocks.WATER)) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        long seed = biomes.seed();
        // the floor, searched no deeper than any ice can reach (the deepest keel)
        int floor = seaLevel;
        int limit = Math.max(minY + 1, seaLevel - 44);
        while (floor > limit && col.get(floor).is(Blocks.WATER)) floor--;
        if (floor < seaLevel && col.get(floor).is(Blocks.WATER)) floor = limit; // deeper than any keel: the floor is out of reach
        if (floor >= seaLevel - 1) return; // too shallow for ice to float in

        if (berg(col, noise, seed, deep, wx, wz, seaLevel, floor)) return;
        floe(col, noise, seed, deep, wx, wz, seaLevel, floor);
    }

    // ------------------------------------------------------------------ pack ice floes

    private static void floe(Column col, NoiseGenerator noise, long seed, boolean deep, int wx, int wz, int sea, int floor) {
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
        double coverage = 0.5 + 0.42 * region + (deep ? 0.08 : 0.0);
        long cell = mix(seed, bx, bz, 3);
        if (unit(cell) >= coverage) return; // an open water cell

        double edge = (d2 - d1) * 0.5; // about the distance to the next plate
        double crackNoise = 0.5 + 0.5 * noise.noise2(wx / 33.0f + 71.0f, wz / 33.0f + 13.0f);
        double crack = 0.35 + 1.9 * crackNoise * crackNoise;
        if (edge < crack) return; // a crack between two plates, water stays

        // thickness: thick in the middle, thinning to the rim
        int base = 2 + (int) (unit(mix(seed, bx, bz, 4)) * 2.99);
        double rimT = smooth(edge / 4.0);
        int thick = Math.max(1, (int) Math.round(base * (0.4 + 0.6 * rimT)));
        // each plate lies a little tilted, a fifth of them riding up on their neighbours
        double gx = (unit(mix(seed, bx, bz, 5)) - 0.5) * 0.14;
        double gz = (unit(mix(seed, bx, bz, 6)) - 0.5) * 0.14;
        double bias = unit(mix(seed, bx, bz, 7)) < 0.2 ? 0.9 : 0.0;
        int tilt = (int) Math.floor((px - fx) * gx + (pz - fz) * gz + bias + 0.5);
        tilt = Math.max(-1, Math.min(1, tilt));
        int top = sea + tilt;
        int bottom = Math.max(floor + 1, top - thick + 1);
        boolean thin = edge < 2.2 || thick <= 1;
        for (int y = bottom; y <= top; y++) {
            col.set(y, thin && y == top ? ICE : (y == bottom && thick >= 3 && unit(mix(seed, wx, wz, y)) < 0.5 ? ICE : PACKED));
        }
        int above = top + 1;
        // pressure ridge: slabs pushed up and piled where plates grind together
        double ridge = noise.noise2(wx / 9.0f - 21.0f, wz / 9.0f + 44.0f);
        if (edge < crack + 2.0 && ridge > 0.3) {
            int h = 1 + (int) ((ridge - 0.3) * 4.0 + unit(mix(seed, wx, wz, 8)) * 1.5);
            h = Math.min(h, 3);
            for (int i = 0; i < h; i++) col.set(above + i, PACKED);
            above += h;
        }
        // snow on the plate
        if (edge > 2.0) {
            double snow = noise.noise2(wx / 14.0f + 5.0f, wz / 14.0f - 3.0f);
            if (snow > -0.25) col.set(above, SNOW[snow > 0.35 ? 2 : 1]);
        }
    }

    // ------------------------------------------------------------------ icebergs

    /** @return true when a berg covers this column (so the floes keep out of it) */
    private static boolean berg(Column col, NoiseGenerator noise, long seed, boolean deep, int wx, int wz, int sea, int floor) {
        int cx0 = Math.floorDiv(wx, BERG_CELL);
        int cz0 = Math.floorDiv(wz, BERG_CELL);
        double chance = deep ? 0.5 : 0.4;
        for (int cx = cx0 - 1; cx <= cx0 + 1; cx++) {
            for (int cz = cz0 - 1; cz <= cz0 + 1; cz++) {
                long h = mix(seed, cx, cz, 20);
                if (unit(h) >= chance) continue;
                double ccx = (cx + 0.2 + 0.6 * unit(mix(seed, cx, cz, 21))) * BERG_CELL;
                double ccz = (cz + 0.2 + 0.6 * unit(mix(seed, cx, cz, 22))) * BERG_CELL;
                double u = unit(mix(seed, cx, cz, 23));
                int kind = (int) (unit(mix(seed, cx, cz, 24)) * 3.0); // 0 tabular, 1 dome, 2 pinnacled
                double radius = kind == 0 ? 11.0 + 13.0 * u : 7.0 + 11.0 * u * u;
                if (Math.abs(wx - ccx) > radius * 1.5 || Math.abs(wz - ccz) > radius * 1.5) continue;
                double angle = unit(mix(seed, cx, cz, 25)) * Math.PI;
                double stretch = 0.55 + 0.45 * unit(mix(seed, cx, cz, 26));
                double dx = wx - ccx, dz = wz - ccz;
                double ca = Math.cos(angle), sa = Math.sin(angle);
                double ax = (dx * ca + dz * sa) / radius;
                double az = (-dx * sa + dz * ca) / (radius * stretch);
                double q = Math.sqrt(ax * ax + az * az);
                q *= 1.0 + 0.32 * noise.noise2(wx / 8.5f + 13.0f * cx, wz / 8.5f - 9.0f * cz) + 0.12 * noise.noise2(wx / 3.5f, wz / 3.5f);
                if (q >= 1.0) continue;

                double hMax = kind == 0 ? 5.0 + 7.0 * u : kind == 1 ? 7.0 + 9.0 * u : 12.0 + 16.0 * u;
                double f;
                if (kind == 0) {
                    f = Math.min(1.0, (1.0 - q) / 0.22);
                } else if (kind == 1) {
                    f = Math.pow(1.0 - q * q, 0.6);
                } else {
                    double ridge = 1.0 - Math.abs(noise.noise2(wx / 5.5f + 2.0f, wz / 5.5f - 4.0f));
                    f = Math.pow(1.0 - q, 0.7) * (0.4 + 0.95 * Math.max(0.0, ridge));
                }
                double rough = noise.noise2(wx / 3.0f, wz / 3.0f) * (kind == 0 ? 0.7 : 1.1);
                int height = (int) Math.round(hMax * f + rough);
                int top = sea + Math.max(height, 0);
                double keelDepth = 2.5 + hMax * (1.3 + 1.2 * unit(mix(seed, cx, cz, 27))) * Math.sqrt(Math.max(0.0, 1.0 - q * q));
                int bottom = Math.max(floor + 1, sea - (int) Math.min(40.0, keelDepth));
                if (bottom > top) continue;

                int capThick = height > 5 ? 1 + (noise.noise2(wx / 6.0f + 3.0f, wz / 6.0f) > 0.0f ? 2 : 1) : 1;
                for (int y = bottom; y <= top; y++) {
                    BlockState s;
                    if (y > top - capThick && y > sea + 2 && q < 0.88) {
                        s = SNOW_BLOCK;
                    } else if (y >= sea - 4 && y <= sea + 1) {
                        s = noise.noise3(wx / 6.0f, y / 3.0f, wz / 6.0f) > -0.3f ? BLUE : PACKED; // the blue band at the waterline
                    } else if (y < sea - 4) {
                        s = noise.noise3(wx / 7.0f, y / 5.0f, wz / 7.0f) > -0.35f ? BLUE : PACKED;
                    } else {
                        s = q > 0.72 && noise.noise3(wx / 5.0f, y / 4.0f, wz / 5.0f) > 0.45f ? BLUE : PACKED; // fresh blue ice on the steep faces
                    }
                    col.set(y, s);
                }
                // a dusting of snow on the flat tops
                if (kind == 0 && top > sea + 2 && q < 0.8) col.set(top + 1, SNOW[1 + ((wx + wz) & 1)]);
                return true;
            }
        }
        return false;
    }
}
