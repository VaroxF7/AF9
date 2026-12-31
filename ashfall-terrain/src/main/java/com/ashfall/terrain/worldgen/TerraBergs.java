package com.ashfall.terrain.worldgen;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.TerraColumns.Column;

/**
 * The icebergs of Arctic Serene: lumps that broke off the glaciers, scattered over open water, thicker in the fjords and thinning out toward
 * the pack ice of the Breakaway Ocean, with a real mountain of ice among them now and then. Size, spacing and the lobed outline follow the icebergs of "The Arctic" in Sprez's Realistic Terrain Generator
 * (LGPL-3.0-only, see docs/ashfall_terrain-arctic-credits.md); the shapes above the water, the keels under it (most of a berg is under water, wider than what shows)
 * and the ice they are made of are Terra's own.
 *
 * <p>Each berg is a function of the seed and its grid cell and each column of the bergs around it, so real chunks and SeedGen agree.
 */
final class TerraBergs {

    private TerraBergs() {}

    private static final BlockState PACKED = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState BLUE = Blocks.BLUE_ICE.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();

    /** The highest a berg can stand over the water, snow included. */
    static final int MAX_HEIGHT = 40;
    /** No keel reaches deeper under the water. */
    static final int DEEPEST_KEEL = 62;

    /**
     * One size of berg: at most one in a cell this wide.
     *
     * @param share    how many cells hold one in the open sea, and how many more (or fewer) do near the coast where the glaciers calve
     * @param radius   the smallest radius and what the biggest has more
     * @param deepest  the deepest keel in blocks
     */
    private record Size(int cell, int salt, double share, double shareNear, double radius, double more, double tall, double deepest) {
        double reach() {
            return (radius + more) * 1.36 * 1.28;
        }
    }

    /** The many small lumps of the reference, bigger ones between them, and out at sea now and then a mountain of ice. */
    private static final Size[] SIZES = {
            new Size(40, 271, 0.14, 0.05, 1.5, 3.2, 0.7, 9.0),
            new Size(72, 71, 0.16, 0.10, 3.6, 9.0, 0.7, 22.0),
            new Size(260, 171, 0.20, -0.20, 19.0, 17.0, 0.82, 58.0)
    };

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    private static long mix(long seed, int x, int z, int salt) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ (salt * 0x165667B19E3779F9L);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    /** How many bergs drift at a place, 0 to 1, from the climate temperature: none in the cold ocean, all of them in the ice-cold sea. */
    private static double drift(double temp) {
        return 1.0 - TerraTerrain.smooth(-0.505f, -0.425f, (float) temp);
    }

    /**
     * How high a berg stands at a place, 0 to 1 of its height. The shapes are the ones that are told apart at sea.
     *
     * @param kind   0 to 1, which shape it is
     * @param q      distance from the middle, 1 at the outline
     * @param along  place along the berg's own axis, -1 to 1
     * @param across place across it
     */
    private static double form(double kind, double q, double along, double across, double turn) {
        double wall = Math.min(1.0, (1.0 - q) * 5.0); // steep where it broke off
        if (kind < 0.26) return Math.pow(1.0 - q * q, 0.62) * (1.0 + 0.28 * along); // dome: rolled over and washed smooth
        if (kind < 0.48) return wall * (0.62 + 0.42 * along); // wedge: one slanting plane
        if (kind < 0.74) {
            // pinnacle: a sharp crest with one or two peaks over lower shoulders
            double side = 0.34 * Math.sin(turn);
            double first = 1.0 - Math.hypot((along - 0.22) * 1.05, across * 1.75 - side), second = 0.74 - Math.hypot((along + 0.42) * 1.35, across * 1.6 + side * 0.5);
            return wall * Math.max(0.24, Math.max(first, second) * 1.12);
        }
        if (kind < 0.90) return wall * (0.47 + 0.05 * along); // table: broken from an ice shelf, flat on top
        // dry dock: two towers with a flooded channel between them
        double channel = TerraTerrain.smooth(0.10f, 0.34f, (float) Math.abs(across + 0.16 * Math.sin(along * 3.0 + turn)));
        return wall * channel * (across > 0.0 ? 0.92 : 0.6) * (1.0 - 0.35 * along * along);
    }

    /**
     * Writes the part of a berg that a water column holds.
     *
     * @param floor the first solid block under the water
     * @return false when no berg reaches this column
     */
    static boolean apply(Column col, TerraBiomeSource biomes, NoiseGenerator n, int wx, int wz, int seaLevel, int floor) {
        long seed = biomes.seed();
        double top = 0.0, keel = 0.0;
        long berg = 0L;
        for (Size size : SIZES) {
            int cell = size.cell, salt = size.salt;
            int ci = Math.floorDiv(wx, cell), cj = Math.floorDiv(wz, cell);
            double most = Math.max(size.share, size.share + size.shareNear), reach = size.reach();
            for (int i = ci - 1; i <= ci + 1; i++) {
                for (int j = cj - 1; j <= cj + 1; j++) {
                    long h = mix(seed, i, j, salt);
                    double share = unit(h);
                    if (share > most) continue; // more than any place has
                    double cx = (i + 0.2 + 0.6 * unit(mix(seed, i, j, salt + 1))) * cell, cz = (j + 0.2 + 0.6 * unit(mix(seed, i, j, salt + 2))) * cell;
                    double dx = wx + 0.5 - cx, dz = wz + 0.5 - cz, d = Math.hypot(dx, dz);
                    if (d > reach) continue;
                    int bx = (int) Math.floor(cx), bz = (int) Math.floor(cz);
                    // more of them where the glaciers calve
                    double here = drift(biomes.climateAt(bx, bz)[0]);
                    if (here <= 0.0) continue;
                    double near = 1.0 - TerraTerrain.smooth(150.0f, 900.0f, (float) -biomes.coastDistanceAt(bx, bz));
                    if (share > here * (size.share + size.shareNear * near)) continue;
                    double u = unit(mix(seed, i, j, salt + 3)), radius = size.radius + size.more * u * u;
                    double p1 = unit(mix(seed, i, j, salt + 4)) * Math.PI * 2.0, p2 = unit(mix(seed, i, j, salt + 5)) * Math.PI * 2.0;
                    double angle = Math.atan2(dz, dx);
                    float grain = (float) Math.max(6.5, radius * 0.45);
                    double lobes = 1.0 + 0.15 * Math.sin(3.0 * angle + p1) + 0.09 * Math.sin(5.0 * angle + p2) + 0.12 * n.noise2(wx / grain + 7.0f * i, wz / grain - 5.0f * j);
                    double q = d / (radius * lobes);
                    double v = unit(mix(seed, i, j, salt + 6));
                    double height = 1.6 + size.tall * radius * (0.3 + 0.7 * v);
                    if (q < 1.0) {
                        double along = (dx * Math.cos(p1) + dz * Math.sin(p1)) / radius, across = (-dx * Math.sin(p1) + dz * Math.cos(p1)) / radius;
                        double t = height * form(unit(mix(seed, i, j, salt + 7)), q, along, across, p2)
                                + n.noise2(wx / (grain * 0.77f) - 11.0f, wz / (grain * 0.77f) + 3.0f) * Math.min(2.6, radius * 0.12);
                        t = Math.max(1.0, Math.min(MAX_HEIGHT - 3, t));
                        if (t > top) {
                            top = t;
                            berg = h;
                        }
                    }
                    double k = d / (radius * lobes * 1.28); // wider under the water
                    if (k < 1.0) {
                        double deep = Math.min(size.deepest, height * 1.9 + 2.0) * Math.pow(1.0 - k * k, 0.55) * (1.0 + 0.2 * n.noise2(wx / 7.0f + 91.0f, wz / 7.0f - 17.0f));
                        if (deep > keel) {
                            keel = deep;
                            if (berg == 0L) berg = h;
                        }
                    }
                }
            }
        }
        int under = Math.min(DEEPEST_KEEL, (int) Math.round(keel));
        if (top <= 0.0 && under < 3) return false;
        int crown = top > 0.0 ? seaLevel + (int) Math.round(top) : seaLevel - 2; // the shelf around a berg lies two blocks under the water
        int bottom = Math.max(floor + 1, seaLevel - under);
        if (crown < bottom) return false;
        // old, dense ice is blue: whole bergs of it now and then, veins and undersides in the others
        boolean blue = (berg >>> 7 & 7) == 0;
        for (int y = bottom; y <= crown; y++) {
            float vein = n.noise3(wx / 13.0f + 5.0f, y / 5.5f, wz / 13.0f - 27.0f);
            boolean dense = blue ? vein > -0.35f : vein > (y <= seaLevel ? 0.18f : 0.40f);
            col.set(y, dense ? BLUE : PACKED);
        }
        if (top >= 2.0 && !blue) {
            // snow on what is level enough to carry it: the crown of the lump
            float cover = n.noise2(wx / 9.0f + 61.0f, wz / 9.0f - 45.0f);
            if (cover > -0.25f) {
                col.set(crown, SNOW);
                if (cover > 0.1f) col.set(crown + 1, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, cover > 0.45f ? 3 : 2));
            }
        }
        return true;
    }
}
