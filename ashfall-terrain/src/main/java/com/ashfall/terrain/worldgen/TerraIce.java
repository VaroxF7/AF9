package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.TerraColumns.Column;

/**
 * The ice of the polar seas (own code): open water with ice drifting on it, never a closed cover. Ragged plates 10 to 20 blocks wide near Arctic Serene,
 * medium floes (rounded, lumpy, a few tall blocky ones with sheer walls) and small brash chunks, each floe with its own
 * look (snow covered, bare pale ice, thin clear ice, blue ice). The floes are not flat: their rims lie at the water line and the
 * surface rises inward in broad hummocks, domes and ridges, one or two blocks above the water (never more, never under it).
 * The ice does not stop at the biome border: a smooth "ice field" value follows the climate temperature and runs on into the cold ocean on one side and
 * into Arctic Serene on the other, where first the big plates round off and break up (the leads widen), then only medium floes and finally single small
 * chunks are left, and the last of them fade out into open water. Arctic Serene keeps a few of those and has the icebergs ({@link TerraBergs}). Replaces the vanilla iceberg features and the flat vanilla ice sheet, which the
 * {@code ashfall_terrain:no_vanilla_ice} biome modifier removes.
 *
 * <p>Everything is a pure function of the seed and the block position, written into a {@link Column} from the surface pass, so the
 * real chunks and the Noviux SeedGen LODs get exactly the same ice, and nothing depends on chunk borders.
 */
public final class TerraIce {

    private TerraIce() {}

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

    /** the most a floe's surface rises above the water (Janne: 1-2 blocks, no bergs) */
    static final int MAX_RISE = 2;

    private static final int FLOE_CELL = 21;
    private static final int MID_CELL = 13;
    private static final int CHUNK_CELL = 6;

    /** Temperatures at which the first chunks drift, at which the ice field is full strength, and between which it opens again toward the ice-cold sea. */
    private static final double FIELD_NONE = -0.325, FIELD_FULL = -0.462, FIELD_OPENS = -0.470, FIELD_OPEN = -0.545;
    /** What is left of the ice field in Arctic Serene: lone chunks and a few thin floes. */
    private static final double SERENE = 0.14;

    /** Columns that may hold ice: the Breakaway Ocean, Arctic Serene, the cold ocean they fade out into, and vanilla's frozen oceans. */
    public static boolean carries(Holder<Biome> biome) {
        return biome.is(Biomes.COLD_OCEAN) || biome.is(Biomes.DEEP_COLD_OCEAN) || icy(biome);
    }

    /** The seas whose surface is this ice and nothing the game freezes over it. */
    static boolean icy(Holder<Biome> biome) {
        if (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)) return true;
        String id = TerraColumns.biomeId(biome);
        return id.equals("ashfall_terrain:breakaway_ocean") || id.equals("ashfall_terrain:arctic_serene");
    }

    /** 0..1 how much pack ice the sea here wants (1 where the Breakaway Ocean meets Arctic Serene, fading to 0 in the cold ocean and to next to nothing in Arctic Serene). */
    static double field(TerraBiomeSource biomes, NoiseGenerator noise, int wx, int wz) {
        double t = biomes.climateAt(wx, wz)[0];
        double f = (FIELD_NONE - t) / (FIELD_NONE - FIELD_FULL);
        if (t < FIELD_OPENS) f = Math.min(f, 1.0 - (1.0 - SERENE) * smooth((FIELD_OPENS - t) / (FIELD_OPENS - FIELD_OPEN)));
        // ragged: lobes and tongues of ice run out into the open water, never a clean contour
        double lobes = 0.13 * noise.noise2(wx / 46.0f + 9.0f, wz / 46.0f - 23.0f) + 0.06 * noise.noise2(wx / 17.0f - 4.0f, wz / 17.0f + 12.0f);
        f += lobes * (f > 0.3 ? 1.0 : 0.25 + f * 2.5);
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
    public static void apply(Column col, TerraBiomeSource biomes, boolean deep, int wx, int wz, int topY, int seaLevel, int minY) {
        if (topY != seaLevel || !col.get(topY).is(Blocks.WATER)) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        double f = field(biomes, noise, wx, wz);
        if (f <= 0.0) return;
        long seed = biomes.seed();
        // the floor, searched no deeper than any ice can reach (the deepest keel)
        int floor = seaLevel;
        int limit = Math.max(minY + 1, seaLevel - TerraBergs.DEEPEST_KEEL - 1);
        while (floor > limit && col.get(floor).is(Blocks.WATER)) floor--;
        if (floor < seaLevel && col.get(floor).is(Blocks.WATER)) floor = limit; // deeper than any keel: the floor is out of reach
        if (floor >= seaLevel - 1) return; // too shallow for ice to float in
        if (TerraBergs.apply(col, biomes, noise, wx, wz, seaLevel, floor)) return;

        Floe floe = new Floe();
        if (!floe(noise, seed, deep, f, wx, wz, floe)) return;
        if (floe.rise > 0) {
            // never a lone block standing up: a raised column rises no higher than its highest neighbour would on its own. A neighbour
            // that is clipped by this rule is clipped to a height one of its own neighbours keeps, so no raised column is left higher
            // than all four of its neighbours. Each column decides it alone, so real chunks and LODs stay the same.
            int highest = 0;
            for (int i = 0; i < 4 && highest < floe.rise; i++) {
                int nx = wx + (i == 0 ? 1 : i == 1 ? -1 : 0);
                int nz = wz + (i == 2 ? 1 : i == 3 ? -1 : 0);
                highest = Math.max(highest, rawRise(biomes, noise, seed, deep, nx, nz, seaLevel));
            }
            floe.rise = Math.min(floe.rise, highest);
        }
        column(col, noise, seed, wx, wz, seaLevel, floor, floe.rise, floe.thick, floe.style, floe.edge);
    }

    /** what one column of ice looks like, before it is written */
    private static final class Floe {
        int style;
        int thick;
        int rise;
        double edge;

        boolean set(int style, int thick, int rise, double edge) {
            this.style = style;
            this.thick = thick;
            this.rise = rise;
            this.edge = edge;
            return true;
        }
    }

    /** @return true when ice covers the column (big plates first, then medium floes, then small chunks, which drift in the leads) */
    private static boolean floe(NoiseGenerator noise, long seed, boolean deep, double f, int wx, int wz, Floe out) {
        if (plates(noise, seed, deep, f, wx, wz, out)) return true;
        if (blobs(noise, seed, f, wx, wz, MID_CELL, 30, 0.30 * smooth(f / 0.85), 0.26, 0.2, true, out)) return true;
        return blobs(noise, seed, f, wx, wz, CHUNK_CELL, 40, 0.34 * Math.sqrt(f) * Math.min(1.0, f * 4.0 + 0.15), 0.2, 0.2, false, out);
    }

    /** the height a column's ice would rise to above the water before the lone-block rule (0 for open water, shallows and land) */
    private static int rawRise(TerraBiomeSource biomes, NoiseGenerator noise, long seed, boolean deep, int wx, int wz, int seaLevel) {
        // the same "too shallow for ice" rule as apply; the terrain height is memoised (the column build reads the neighbours' heights anyway)
        if (TerraColumns.rawHeight(biomes, wx, wz, seaLevel) >= seaLevel - 1) return 0;
        double f = field(biomes, noise, wx, wz);
        if (f <= 0.0) return 0;
        Floe floe = new Floe();
        return floe(noise, seed, deep, f, wx, wz, floe) ? floe.rise : 0;
    }

    // ------------------------------------------------------------------ keeping the game's freeze off the pack ice

    /** blocks from the water line up that {@link #rememberSurface} keeps: the water line, the ice above it and the snow on top */
    private static final int KEPT = TerraBergs.MAX_HEIGHT + 3;

    /**
     * The water line and the ice and snow above it in the frozen-ocean columns of one chunk, taken before the biome features run.
     *
     * <p>The game's {@code freeze_top_layer} feature is removed from the frozen oceans, but it still runs over a whole chunk whenever the
     * chunk's corner lies in another cold biome (a snowy beach or tundra next to the sea). It then froze the open leads between the floes into
     * a flat ice sheet with straight chunk-border edges and dropped one-layer snow on the blue ice: odd blocks on top of the floes, and not
     * what the Noviux SeedGen LODs show (they never run the biome features). {@link #restoreSurface} undoes exactly those two changes.
     */
    static final class Surface {
        private final int minX, minZ, sea;
        private final BlockState[] states; // 256 columns x KEPT, null where the column is no icy sea

        private Surface(int minX, int minZ, int sea, BlockState[] states) {
            this.minX = minX;
            this.minZ = minZ;
            this.sea = sea;
            this.states = states;
        }
    }

    /** @return the frozen-ocean water line of the chunk, or null when the chunk has no frozen ocean */
    static Surface rememberSurface(ChunkAccess chunk, int sea) {
        if (sea < chunk.getMinBuildHeight() || sea + KEPT > chunk.getMaxBuildHeight()) return null;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockState[] states = null;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int qx = 0; qx < 4; qx++) {
            for (int qz = 0; qz < 4; qz++) {
                Holder<Biome> b = chunk.getNoiseBiome(QuartPos.fromBlock(minX) + qx, QuartPos.fromBlock(sea), QuartPos.fromBlock(minZ) + qz);
                if (!icy(b)) continue;
                if (states == null) states = new BlockState[256 * KEPT];
                for (int lx = qx * 4; lx < qx * 4 + 4; lx++) {
                    for (int lz = qz * 4; lz < qz * 4 + 4; lz++) {
                        int base = (lx * 16 + lz) * KEPT;
                        for (int i = 0; i < KEPT; i++) states[base + i] = chunk.getBlockState(at.set(minX + lx, sea + i, minZ + lz));
                    }
                }
            }
        }
        return states == null ? null : new Surface(minX, minZ, sea, states);
    }

    /** turns the freeze feature's ice in the leads back into water and takes away the snow it added on the floes */
    static void restoreSurface(ChunkAccess chunk, Surface surface) {
        if (surface == null) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int base = (lx * 16 + lz) * KEPT;
                if (surface.states[base] == null) continue;
                for (int i = 0; i < KEPT; i++) {
                    BlockState was = surface.states[base + i];
                    at.set(surface.minX + lx, surface.sea + i, surface.minZ + lz);
                    BlockState now = chunk.getBlockState(at);
                    if (now == was) continue;
                    boolean frozenLead = now.is(Blocks.ICE) && was.is(Blocks.WATER);
                    boolean newSnow = now.is(Blocks.SNOW) && (was.isAir() || was.is(Blocks.SNOW));
                    if (frozenLead || newSnow) chunk.setBlockState(at, was, false);
                }
            }
        }
    }

    // ------------------------------------------------------------------ height above the water

    /**
     * The hummocky surface of a floe: broad, gentle swells (a dozen blocks across) with a ragged outline, so the raised parts are
     * patches and ridges of many blocks and never a lone block standing up. 0..1.
     */
    private static double hummocks(NoiseGenerator noise, int wx, int wz) {
        double broad = noise.noise2(wx / 12.0f + 57.0f, wz / 12.0f - 41.0f);
        double fine = noise.noise2(wx / 7.0f - 19.0f, wz / 7.0f + 66.0f);
        return Math.max(0.0, Math.min(1.0, 0.5 + 0.5 * broad + 0.1 * fine));
    }

    /** @return blocks the surface stands above the water, 0..{@link #MAX_RISE} */
    private static int rise(double h) {
        return Math.max(0, Math.min(MAX_RISE, (int) Math.floor(h)));
    }

    // ------------------------------------------------------------------ writing one floe

    /**
     * @param edge   blocks to the rim of the floe (0 at the rim)
     * @param style  0 snow covered, 1 bare pale, 2 thin clear ice, 3 blue ice
     * @param thick  blocks of ice under the water line (1..4); the part above the water comes on top
     * @param rise   blocks the top stands above the water (0..{@link #MAX_RISE}), the top is never below the water line
     */
    private static void column(Column col, NoiseGenerator noise, long seed, int wx, int wz, int sea, int floor, int rise, int thick, int style, double edge) {
        int top = sea + rise;
        int bottom = Math.max(floor + 1, sea - thick + 1);
        boolean thin = edge < 1.6 || thick <= 1;
        for (int y = bottom; y <= top; y++) {
            BlockState s;
            if (style == 2) {
                s = ICE;
            } else if (style == 3) {
                s = y == top && thin ? PACKED : BLUE;
            } else if (thin && y == top && rise == 0) {
                s = ICE;
            } else if (y == bottom && thick >= 3 && y < sea && unit(mix(seed, wx, wz, y)) < 0.5) {
                s = ICE;
            } else if (style == 1 && y < top && edge > 3.0 && noise.noise2(wx / 5.0f + 30.0f, wz / 5.0f - 2.0f) > 0.25f) {
                // blue veins only inside the floe (its flanks and under water), never as odd spots on the white top
                s = BLUE;
            } else {
                s = PACKED;
            }
            col.set(y, s);
        }
        // snow on the top: always in the air above the floe (the top is never under the water line)
        int above = top + 1;
        if (style == 0 && edge > 1.5 && thick > 1) {
            double snow = noise.noise2(wx / 14.0f + 5.0f, wz / 14.0f - 3.0f);
            if (snow > -0.55) col.set(above, SNOW[snow > 0.35 ? 2 : 1]);
        } else if (style == 1 && edge > 2.5 && noise.noise2(wx / 9.0f - 6.0f, wz / 9.0f + 1.0f) > 0.2f) {
            col.set(above, SNOW[1]);
        }
    }

    // ------------------------------------------------------------------ big plates

    /** @return true when a plate covers this column (open cells and the cracks between plates are left to the smaller floes) */
    private static boolean plates(NoiseGenerator noise, long seed, boolean deep, double f, int wx, int wz, Floe out) {
        double presence = smooth((f - 0.35) / 0.45);
        if (presence <= 0.0) return false;
        // domain warp: the plate outlines are ragged, never straight
        double px = wx + noise.noise2(wx / 17.0f + 3.0f, wz / 17.0f - 5.0f) * 6.0 + noise.noise2(wx / 6.5f - 7.0f, wz / 6.5f + 2.0f) * 1.6;
        double pz = wz + noise.noise2(wx / 17.0f - 11.0f, wz / 17.0f + 9.0f) * 6.0 + noise.noise2(wx / 6.5f + 5.0f, wz / 6.5f - 8.0f) * 1.6;
        int cx0 = (int) Math.floor(px / FLOE_CELL);
        int cz0 = (int) Math.floor(pz / FLOE_CELL);
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        int bx = 0, bz = 0;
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
                } else if (d < d2) {
                    d2 = d;
                }
            }
        }
        // how much of the sea is pack ice here: broad regions of dense floes and regions of open leads
        double region = 0.5 + 0.5 * noise.noise2(wx / 190.0f + 31.0f, wz / 190.0f - 17.0f);
        double coverage = (0.10 + 0.52 * region * region + (deep ? 0.04 : 0.0)) * presence;
        long cell = mix(seed, bx, bz, 3);
        if (unit(cell) >= coverage) return false; // an open water cell

        double edge = (d2 - d1) * 0.5; // about the distance to the next plate
        double crackNoise = 0.5 + 0.5 * noise.noise2(wx / 33.0f + 71.0f, wz / 33.0f + 13.0f);
        // the leads widen as the ice field thins, so the plates round off and break up before they vanish
        double crack = 0.35 + 1.9 * crackNoise * crackNoise + (1.0 - presence) * 7.0;
        if (edge < crack) return false; // a crack between two plates; smaller floes may drift in it
        edge -= crack;

        // thickness under the water: thick in the middle, thinning to the rim
        int base = 2 + (int) (unit(mix(seed, bx, bz, 4)) * 2.99);
        double rimT = smooth((edge + crack) / 4.0);
        int thick = Math.max(1, (int) Math.round(base * (0.4 + 0.6 * rimT)));
        double sv = unit(mix(seed, bx, bz, 9));
        int style = sv < 0.68 ? 0 : sv < 0.87 ? 1 : sv < 0.96 ? 2 : 3; // most floes carry snow
        if (style == 2) {
            // thin new ice lies flat on the water
            out.set(style, 1, 0, edge + 1.0);
            return true;
        }
        // the surface: low at the rim, rising inward in broad hummocks; each plate has its own relief, from nearly flat to hilly
        double relief = 0.45 + 2.3 * unit(mix(seed, bx, bz, 5));
        double h = relief * smooth((edge - 0.6) / 3.6) * (0.3 + 0.9 * hummocks(noise, wx, wz));
        // pressure ridges: a raised band two to three blocks wide just in from the rim, where plates grind together; long and continuous
        // along the rim (the band has a flat top, so it never thins out to a line of single blocks)
        double ridge = noise.noise2(wx / 14.0f - 21.0f, wz / 14.0f + 44.0f);
        if (ridge > 0.3) {
            double band = smooth((edge - 0.4) / 0.8) * smooth((3.6 - edge) / 0.8);
            if (band > 0.5) h = Math.max(h, ridge > 0.62 ? 2.0 : 1.0);
        }
        out.set(style, thick, rise(h), edge + 1.0);
        return true;
    }

    // ------------------------------------------------------------------ medium floes and small chunks

    /**
     * Rounded, lumpy floes of one size class, one (jittered) per grid cell where the cell is picked.
     *
     * @return true when a floe covers this column
     */
    private static boolean blobs(NoiseGenerator noise, long seed, double f, int wx, int wz,
                                 int cell, int salt, double density, double radiusBase, double radiusVar, boolean mayBeTall, Floe out) {
        if (density <= 0.0) return false;
        int cx0 = Math.floorDiv(wx, cell);
        int cz0 = Math.floorDiv(wz, cell);
        double region = 0.7 + 0.3 * noise.noise2(wx / 120.0f - 5.0f + salt, wz / 120.0f + 19.0f);
        double best = 0.0;
        int bcx = 0, bcz = 0;
        double brad = 0;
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
                    brad = radius;
                }
            }
        }
        if (best <= 0.0) return false;
        double edge = best * brad * 0.8;
        double sv = unit(mix(seed, bcx, bcz, salt + 6));
        boolean tall = mayBeTall && sv < 0.14 && f > 0.5;
        int style = tall ? 1 : sv < 0.55 ? 0 : sv < 0.76 ? 1 : sv < 0.92 ? 2 : 3;
        int thick = 1 + (int) (unit(mix(seed, bcx, bcz, salt + 7)) * 2.99 * smooth(edge / 3.0 + 0.3));
        double lift = unit(mix(seed, bcx, bcz, salt + 8));
        int rise = 0;
        if (tall) {
            // a blocky slab with sheer walls riding high in the water
            rise = 1 + (int) (lift * 1.99);
            thick = 3 + (int) (unit(mix(seed, bcx, bcz, salt + 9)) * 2.0);
        } else if (style == 2) {
            thick = 1; // thin clear ice lies flat
        } else if (cell <= CHUNK_CELL) {
            thick = Math.min(thick, 2); // small chunks are brash: flat on the water
        } else if (brad >= 3.6) {
            // medium floes big enough for it: a low dome or hummocks, from flat (most) to two blocks in the middle
            double relief = lift < 0.4 ? 0.0 : 0.8 + 2.0 * (lift - 0.4) / 0.6;
            rise = rise(relief * smooth((edge - 0.5) / 2.6) * (0.55 + 0.6 * hummocks(noise, wx, wz)));
        }
        return out.set(style, thick, rise, edge);
    }
}
