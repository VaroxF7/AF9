package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Wisconsin Dells: a broad, dark river lying between sheer walls of pale banded sandstone, pillars (like Stand Rock) standing in the water off the
 * walls, and pine, oak and maple forest on every rim. The look follows the Dells of the Wisconsin River as the SRTG mod ("Dells of the Wisconsin"
 * continent: plateau, ledges, amphitheatres and pillars) shows it; the shapes here are Terra's own code, nothing of SRTG's (LGPL) is copied.
 *
 * <p>The biome is placed by the climate pools like any forest. Inside it the dells are landmarks, a pure function of the world seed and the position
 * (a coarse grid of cells, each may hold one dell; every column asks the dells around it), so any chunk order and SeedGen give the same result and
 * every chunk writes only inside itself. Terrain height is untouched: a dell is only made where the ground is level (a basin with a water level a
 * little under the ground at its centre, walls raised or cut to a rim level, the rim blended back into the ground).</p>
 */
public final class TerraDells {

    private TerraDells() {}

    public static final String ID = "ashfall_terrain:wisconsin_dells";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(TerraColumns.biomeId(biome));
    }

    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState[] ACCENT = {
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.yellow().defaultBlockState(), Blocks.DYED_TERRACOTTA.brown().defaultBlockState(),
            Blocks.TERRACOTTA.defaultBlockState(),
    };

    /** The pale banded rock of the walls: thick cream sandstone beds, a thin tan or brown seam at the top of some beds; tilted, warped, never straight. */
    static BlockState stratum(NoiseGenerator noise, int wx, int y, int wz) {
        float warp = noise.noise2(wx / 40.0f + 31.0f, wz / 40.0f - 17.0f) * 2.6f + noise.noise2(wx / 13.0f - 5.0f, wz / 13.0f + 9.0f) * 0.7f;
        float tilt = wx * 0.018f - wz * 0.027f;
        float pos = (y + warp + tilt) / 4.3f;
        int band = (int) Math.floor(pos);
        float frac = pos - band;
        int h = band * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        if (frac > 0.78f && Math.floorMod(h, 5) <= 2) return ACCENT[Math.floorMod(h >>> 8, ACCENT.length)];
        return SANDSTONE;
    }

    // ------------------------------------------------------------------------------------------------------------ layout

    static final int CELL = 192;
    /** No part of a dell (core, walls, blend, pillars) reaches farther than this from its centre. */
    static final int REACH = 150;
    private static final double RING = 1.22;
    private static final double BLEND = 1.55;

    /** A stone pillar standing off the wall: {@code top} an absolute y. */
    record Pillar(int x, int z, float r, int top, boolean green) {}

    /** One dell: a river lens of length 2*len and width about 2*hw along the angle {@code ang}, its water level, its rim level and its pillars. */
    record Dell(int cx, int cz, int x, int z, double ang, double len, double hw, int water, int rim, long salt, List<Pillar> pillars) {}

    static Dell dellOfCell(TerraBiomeSource biomes, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + cx * 341873128712L + cz * 132897987541L + 0xD311L);
        if (r.nextDouble() > 0.80) return null;
        int x = cx * CELL + 60 + r.nextInt(CELL - 120);
        int z = cz * CELL + 60 + r.nextInt(CELL - 120);
        if (!is(biomes.getBiomeAtBlock(x, z))) return null;
        int ground = TerraColumns.rawHeight(biomes, x, z, seaLevel);
        if (ground < seaLevel + 7 || ground > seaLevel + 110) return null;
        // a dell stands clear of the real rivers: its walls would be banks built into their water
        if (TerraRivers.at(biomes.getTerrainNoise(), biomes.getContinents(), x, z).bank() < REACH + 10) return null;
        double ang = r.nextDouble() * Math.PI;
        double len = 80 + r.nextInt(36);
        double hw = 12 + r.nextInt(8);
        // the dell needs level ground: the ends and both banks within a few blocks of the centre's height
        double ca = Math.cos(ang), sa = Math.sin(ang);
        double[][] probes = {{len * 0.9, 0}, {-len * 0.9, 0}, {0, hw + 16}, {0, -(hw + 16)}, {len * 0.5, hw + 12}, {-len * 0.5, -(hw + 12)}};
        for (double[] p : probes) {
            int px = x + (int) Math.round(p[0] * ca - p[1] * sa);
            int pz = z + (int) Math.round(p[0] * sa + p[1] * ca);
            if (!is(biomes.getBiomeAtBlock(px, pz))) return null;
            if (Math.abs(TerraColumns.rawHeight(biomes, px, pz, seaLevel) - ground) > 9) return null;
        }
        int water = ground - 2;
        int rim = water + 6 + r.nextInt(4);
        List<Pillar> pillars = new ArrayList<>();
        int count = 7 + r.nextInt(6);
        for (int i = 0; i < count; i++) {
            double u = (r.nextDouble() * 1.5 - 0.75) * len;
            double side = r.nextBoolean() ? 1 : -1;
            double v = side * hw * (0.35 + 0.6 * r.nextDouble());
            int px = x + (int) Math.round(u * ca - v * sa);
            int pz = z + (int) Math.round(u * sa + v * ca);
            float pr = 2.4f + (float) r.nextDouble() * 2.6f;
            pillars.add(new Pillar(px, pz, pr, rim - 1 + r.nextInt(6), r.nextDouble() < 0.6));
        }
        return new Dell(cx, cz, x, z, ang, len, hw, water, rim, r.nextLong(), List.copyOf(pillars));
    }

    static List<Dell> dellsNear(TerraBiomeSource biomes, long seed, ChunkPos chunkPos, int seaLevel) {
        int minX = chunkPos.getMinBlockX() - REACH, maxX = chunkPos.getMaxBlockX() + REACH;
        int minZ = chunkPos.getMinBlockZ() - REACH, maxZ = chunkPos.getMaxBlockZ() + REACH;
        List<Dell> out = new ArrayList<>(2);
        for (int cx = Math.floorDiv(minX, CELL); cx <= Math.floorDiv(maxX, CELL); cx++) {
            for (int cz = Math.floorDiv(minZ, CELL); cz <= Math.floorDiv(maxZ, CELL); cz++) {
                Dell d = dellOfCell(biomes, seed, cx, cz, seaLevel);
                if (d != null) out.add(d);
            }
        }
        return out;
    }

    /** Distance measure of a column from the dell: below 1 is water, 1 to {@value #RING} the wall tops, to {@value #BLEND} the blend back into the ground. */
    static double measure(NoiseGenerator noise, Dell d, int wx, int wz) {
        double dx = wx - d.x(), dz = wz - d.z();
        double ca = Math.cos(d.ang()), sa = Math.sin(d.ang());
        double u = dx * ca + dz * sa;
        double v = -dx * sa + dz * ca;
        if (Math.abs(u) > d.len() * 1.3 || Math.abs(v) > d.hw() * 4 + 30) return 99.0;
        double off = d.salt() % 997;
        v -= 13.0 * noise.noise2((float) (u / 46.0 + off), (float) (off * 0.37)); // the river winds
        double w = d.hw() * (0.85 + 0.3 * noise.noise2((float) (u / 28.0 - off), (float) (off * 0.11 + 5.0))); // and breathes: bays and narrows
        double q = Math.abs(u) / d.len();
        double edge = 0.05 * noise.noise2(wx / 7.0f + (float) off, wz / 7.0f - (float) off); // ragged
        return Math.abs(v) / w + q * q * q + edge;
    }

    private static float smooth(double a, double b, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    /** What one column of the dell looks like. {@code kind}: 0 untouched, 1 water, 2 wall, 3 blend. */
    record Plan(int kind, int floor, int top) {
        static final Plan NONE = new Plan(0, 0, 0);
    }

    static Plan plan(NoiseGenerator noise, Dell d, int wx, int wz, int ground) {
        double m = measure(noise, d, wx, wz);
        if (m >= BLEND) return Plan.NONE;
        if (m < 1.0) {
            int bed = d.water() - 2 - Math.round(4.0f * (float) Math.pow(1.0 - m, 0.7));
            return new Plan(1, Math.min(bed, ground), d.water());
        }
        if (m < RING) return new Plan(2, d.water() - 2, d.rim());
        int target = Math.round(d.rim() + (ground - d.rim()) * smooth(RING, BLEND, m));
        return new Plan(3, ground, target);
    }

    private static float pillarProfile(NoiseGenerator noise, Pillar p, int wx, int wz) {
        double dx = wx - p.x(), dz = wz - p.z();
        double dist = Math.sqrt(dx * dx + dz * dz);
        float edge = 1.0f + 0.22f * noise.noise2(wx / 4.0f + p.x() * 0.31f, wz / 4.0f + p.z() * 0.17f);
        return (float) (dist / (p.r() * edge));
    }

    // ------------------------------------------------------------------------------------------------------------ apply

    public static void populateLandmarks(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int seaLevel) {
        long seed = level.getSeed();
        List<Dell> near = dellsNear(biomes, seed, chunkPos, seaLevel);
        if (near.isEmpty()) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minBuild = level.getMinY();
        int maxBuild = (level.getMaxY() + 1) - 2;
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                Dell best = null;
                double bestM = 99.0;
                for (Dell d : near) {
                    double m = measure(noise, d, x, z);
                    if (m < bestM) {
                        bestM = m;
                        best = d;
                    }
                }
                Pillar pillar = null;
                Dell pillarDell = null;
                for (Dell d : near) {
                    for (Pillar pl : d.pillars()) {
                        if (Math.abs(pl.x() - x) <= 8 && Math.abs(pl.z() - z) <= 8 && pillarProfile(noise, pl, x, z) < 1.0f) {
                            pillar = pl;
                            pillarDell = d;
                        }
                    }
                }
                if (best == null || (bestM >= BLEND && pillar == null)) continue;
                int ground = TerraColumns.rawHeight(biomes, x, z, seaLevel);
                Plan plan = best == null ? Plan.NONE : plan(noise, best, x, z, ground);
                int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z); // first free y (trees and leaves of vanilla features count)
                if (plan.kind() == 0 && pillar == null) continue;
                applyColumn(level, p, noise, plan, pillar, pillarDell, x, z, ground, surface, minBuild, maxBuild);
            }
        }
    }

    private static void applyColumn(WorldGenLevel level, BlockPos.MutableBlockPos p, NoiseGenerator noise, Plan plan, Pillar pillar, Dell pillarDell, int x, int z,
            int ground, int surface, int minBuild, int maxBuild) {
        int top = plan.top();
        int clearFrom = Math.max(surface, ground + 1);
        switch (plan.kind()) {
            case 1 -> {
                // water: carve down to the bed, water to the level, air above
                for (int y = Math.min(clearFrom, maxBuild); y > plan.floor(); y--) {
                    set(level, p, x, y, z, y <= top ? WATER : AIR, minBuild, maxBuild);
                }
                set(level, p, x, plan.floor(), z, SAND, minBuild, maxBuild);
                set(level, p, x, plan.floor() - 1, z, SANDSTONE, minBuild, maxBuild);
            }
            case 2 -> {
                // wall: the exposed beds from below the water up to the rim, with a grass lip
                for (int y = Math.min(clearFrom, maxBuild); y > top; y--) set(level, p, x, y, z, AIR, minBuild, maxBuild);
                for (int y = top; y >= plan.floor(); y--) set(level, p, x, y, z, y == top ? GRASS : stratum(noise, x, y, z), minBuild, maxBuild);
            }
            case 3 -> {
                // blend: raise with soil or cut down to the target, grass on top
                for (int y = Math.min(clearFrom, maxBuild); y > top; y--) set(level, p, x, y, z, AIR, minBuild, maxBuild);
                for (int y = top; y > ground && y >= minBuild; y--) set(level, p, x, y, z, y == top ? GRASS : DIRT, minBuild, maxBuild);
                if (top <= ground) {
                    set(level, p, x, top, z, GRASS, minBuild, maxBuild);
                    set(level, p, x, top - 1, z, DIRT, minBuild, maxBuild);
                }
            }
            default -> {}
        }
        if (pillar != null) {
            int floor = plan.kind() == 1 ? plan.floor() : ground;
            int ptop = Math.min(pillar.top() - (pillarProfile(noise, pillar, x, z) > 0.8f ? 1 : 0), maxBuild);
            for (int y = Math.max(floor, minBuild); y <= ptop; y++) {
                BlockState put = stratum(noise, x, y, z);
                if (pillar.green()) {
                    if (y == ptop) put = GRASS;
                    else if (y >= ptop - 1) put = DIRT;
                }
                set(level, p, x, y, z, put, minBuild, maxBuild);
            }
        }
    }

    private static void set(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int y, int z, BlockState state, int minBuild, int maxBuild) {
        if (y < minBuild || y > maxBuild) return;
        p.set(x, y, z);
        if (level.getBlockState(p) != state) level.setBlock(p, state, 2);
    }
}
