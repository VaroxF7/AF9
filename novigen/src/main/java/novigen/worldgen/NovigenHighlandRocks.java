package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;

import novigen.util.NoiseGenerator;
import novigen.worldgen.NovigenSandSweptRocks.Built;
import novigen.worldgen.NovigenSandSweptRocks.Rock;

/**
 * The rocks of the Highland Savanna: the desert and mossy rock prefabs in the white and brown stone of the massifs ({@link NovigenRockLook#HIGHLAND}), two or three
 * leaning on each other like pieces that came down from the walls, at the foot of a massif where there is one near.
 *
 * <p>No rock stands twice within {@link #APART} blocks: every cell of the grid draws a number for every prefab, and a prefab belongs to the cell that drew the highest
 * one among all cells within {@link #WINDOW}. So two cells that near to each other never own the same one, and each cell finds out by itself what it owns: a pure
 * function of the seed, the same for every chunk and for Noviux SeedGen.</p>
 */
final class NovigenHighlandRocks {

    private NovigenHighlandRocks() {}

    /** The kind of these rocks in the cache of cells ({@link NovigenBiomeSource#sandSweptRocks}). */
    static final int KIND = 7;

    static final int CELL = 112;
    /** Cells to each side in which a prefab stands once. */
    private static final int WINDOW = 2;
    /** The first rock of a group keeps this far inside its cell, the others stand at most {@link #LEAN} blocks from it. */
    private static final int MARGIN = 28, LEAN = 38;
    /** The middles of two rocks of the same prefab are at least this far apart. */
    static final int APART = (WINDOW + 1) * CELL - (CELL - 2 * MARGIN) - 2 * LEAN;

    static final int PREFABS = NovigenSandSweptRocks.DESERT_ROCKS + NovigenRockHills.MOSSY.length;
    private static final int PLACES = 16, MOST = 3;
    /** How much the ground under a rock may rise and fall: the grass below the walls is a slope. */
    private static final int SPREAD = 14;
    /** Blocks from the wall of a massif within which a rock may stand by itself, as a piece of it. */
    private static final float FOOT = 32.0f;

    private static NovigenPrefab prefab(int i) {
        return i < NovigenSandSweptRocks.DESERT_ROCKS ? NovigenSandSweptRocks.desertRock(i) : NovigenRockHills.mossy(i - NovigenSandSweptRocks.DESERT_ROCKS);
    }

    private static long draw(long seed, int cx, int cz, int prefab) {
        return NovigenSandSweptRocks.random(seed, cx, cz, 0x41D0L + prefab * 0x5851F42D4C957F2DL).nextLong();
    }

    /** The prefabs that belong to a cell and to no other cell within {@link #WINDOW}, in the order of its numbers: about one and a half on average. */
    static List<Integer> owned(long seed, int cx, int cz) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < PREFABS; i++) {
            if (highest(seed, cx, cz, i)) out.add(i);
        }
        out.sort((a, b) -> Long.compare(draw(seed, cx, cz, b), draw(seed, cx, cz, a)));
        return out;
    }

    private static boolean highest(long seed, int cx, int cz, int prefab) {
        long mine = draw(seed, cx, cz, prefab);
        for (int dx = -WINDOW; dx <= WINDOW; dx++) {
            for (int dz = -WINDOW; dz <= WINDOW; dz++) {
                if ((dx != 0 || dz != 0) && draw(seed, cx + dx, cz + dz, prefab) >= mine) return false;
            }
        }
        return true;
    }

    /** The group of rocks of a cell, at the one of a few places that lies nearest to the wall of a massif and carries it. */
    static List<Rock> rocksOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = NovigenSandSweptRocks.random(seed, cx, cz, 0x4A6BL);
        NoiseGenerator noise = biomes.getTerrainNoise();
        boolean open = r.nextDouble() < 0.7; // the others only near a wall
        int[] xs = new int[PLACES], zs = new int[PLACES];
        float[] in = new float[PLACES];
        boolean any = false;
        for (int i = 0; i < PLACES; i++) {
            xs[i] = cx * CELL + MARGIN + r.nextInt(CELL - 2 * MARGIN);
            zs[i] = cz * CELL + MARGIN + r.nextInt(CELL - 2 * MARGIN);
            in[i] = Float.NEGATIVE_INFINITY;
            if (!NovigenHighlands.is(biomes.getBiomeAtBlock(xs[i], zs[i]))) continue;
            NovigenHighlands.Ground g = NovigenHighlands.ground(biomes, noise, xs[i], zs[i]);
            if (g.in > 0.0f || g.basin > -12.0f || !open && g.in < -90.0f) continue; // not on a massif, nor at the edge or on the floor of a basin
            in[i] = g.in;
            any = true;
        }
        if (!any) return List.of();
        List<Integer> own = owned(seed, cx, cz);
        if (own.isEmpty()) return List.of();
        long way = r.nextLong();
        for (int tried = 0; tried < PLACES; tried++) {
            int best = 0;
            for (int i = 1; i < PLACES; i++) if (in[i] > in[best]) best = i;
            if (in[best] == Float.NEGATIVE_INFINITY) break;
            boolean foot = in[best] > -FOOT;
            in[best] = Float.NEGATIVE_INFINITY;
            List<Rock> group = group(biomes, built, own, foot, new SplittableRandom(way), xs[best], zs[best], seaLevel);
            if (!group.isEmpty()) return group;
        }
        return List.of();
    }

    /** Up to three rocks, the others leaning on the first. Out on the plateau only one of the broad mossy ones may stand alone. */
    private static List<Rock> group(NovigenBiomeSource biomes, Built built, List<Integer> own, boolean foot, SplittableRandom r, int x, int z, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        int first = own.get(0);
        out.addAll(set(biomes, built, first, x, z, r.nextInt(NovigenPrefab.TURNS), seaLevel));
        if (out.isEmpty()) return List.of();
        double way = r.nextDouble() * Math.PI * 2.0;
        for (int i = 1; i < own.size() && out.size() < MOST; i++) {
            int turn = r.nextInt(NovigenPrefab.TURNS);
            for (int k = 0; k < 5; k++) {
                double a = way + k * 1.1;
                List<Rock> rock = lean(biomes, built, out.get(0), own.get(i), a, turn, seaLevel);
                if (rock.isEmpty()) continue;
                out.addAll(rock);
                way = a + 1.9 + r.nextDouble() * 1.2; // the next one on another side
                break;
            }
        }
        return out.size() > 1 || foot || first >= NovigenSandSweptRocks.DESERT_ROCKS ? List.copyOf(out) : List.of();
    }

    /** A rock beside another one, so near that they grow into each other by a few blocks. */
    private static List<Rock> lean(NovigenBiomeSource biomes, Built built, Rock on, int prefab, double a, int turn, int seaLevel) {
        Rock at = null;
        for (int d = LEAN; d >= 8 && (at == null || !touch(on, at)); d -= 2) at = beside(on, prefab, a, d, turn);
        if (at == null || !touch(on, at)) return List.of();
        double d = Math.hypot(at.x() - on.x(), at.z() - on.z());
        Rock nearer = beside(on, prefab, a, d - 4.0, turn);
        if (touch(on, nearer)) at = nearer;
        return set(biomes, built, prefab, at.x(), at.z(), turn, seaLevel);
    }

    private static Rock beside(Rock on, int prefab, double a, double d, int turn) {
        return new Rock(prefab(prefab), on.x() + (int) Math.round(Math.cos(a) * d), on.z() + (int) Math.round(Math.sin(a) * d), on.base(), turn);
    }

    static boolean touch(Rock a, Rock b) {
        int reach = a.reach();
        for (int x = a.x() - reach; x <= a.x() + reach; x++) {
            for (int z = a.z() - reach; z <= a.z() + reach; z++) {
                if (a.covers(x, z) && b.covers(x, z)) return true;
            }
        }
        return false;
    }

    private static List<Rock> set(NovigenBiomeSource biomes, Built built, int prefab, int x, int z, int turn, int seaLevel) {
        List<Rock> rock = NovigenSandSweptRocks.set(prefab(prefab), biomes, NovigenHighlands::is, built, x, z, turn, seaLevel, SPREAD);
        return rock.isEmpty() ? rock : List.of(new Rock(rock.get(0).prefab(), x, z, rock.get(0).base(), turn, NovigenRockLook.HIGHLAND));
    }

    /** All rocks of the Highland Savanna that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        NovigenSandSweptRocks.collect(out, biomes, built, seed, chunk, seaLevel, KIND, CELL, NovigenRockHills.MOSSY_REACH + LEAN - MARGIN);
        return out;
    }

    /** Builds the rocks of one chunk, inside the chunk only; before the trees and plants, which then grow round them. */
    static void populate(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, StructureManager structures, int seaLevel) {
        ServerLevel server = level.getLevel();
        Built places = server == null ? Built.NONE : (x, z, radius) -> NovigenSandSweptRocks
                .builtPlaces(server.getChunkSource().getGeneratorState(), NovigenHighlands::is).near(x, z, radius);
        NovigenSandSwept.build(level, chunk, near(biomes, places, level.getSeed(), chunk, seaLevel), structures, seaLevel);
    }
}
