package com.ashfall.terrain.worldgen;

import static com.ashfall.terrain.worldgen.TerraTerrain.lerp;
import static com.ashfall.terrain.worldgen.TerraTerrain.smooth;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The Highland Savanna, which took the place of the Badlands: a rolling savanna plateau with sunken red basins behind white escarpments, and in the
 * middle of it massifs of white terracotta. A massif stands on a grassy apron and is built of thick beds, each a ribbed wall with a round top edge and
 * a grassy ledge on it, split by gullies and hollows into round buttresses with a flat to domed top; here and there a block of it is thrown up along a fault and shows a steep
 * wall of plain terracotta on that side.
 *
 * The detail follows the rock: beds, seams along their feet, and ribs from foot to top. Finer noise than the ribs (6.5 blocks) must not touch the height: the
 * first version had it (too rugged for Janne), the second was flat plates (too square), the third had no ribs and seams at all (too plain).
 *
 * This class is its terrain: {@link #height} is called by {@link TerraTerrain#computeHeightF} and mirrored line for line in {@code terrain_parts.cl}. What
 * lies and grows on it is {@link TerraHighlandsGround}. See {@code docs/ashfall_terrain-highland-savanna.md} for the measures it was built from.
 */
public final class TerraHighlands {

    private TerraHighlands() {}

    public static final String ID = "ashfall_terrain:highland_savanna";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(TerraColumns.biomeId(biome));
    }

    // ------------------------------------------------------------------------------------------------------------ terrain

    /** Distance over which the wall of a massif climbs from the apron to the top. */
    static final float WALL = 64.0f;
    /** Thickness of a rock bed. */
    static final float BED = 10.5f;
    /** Blocks past its edge at which the floor of a sunken basin begins. */
    static final float FLOOR = 7.0f;

    /** What {@link #height} finds out about a column, for the paint. */
    static final class Ground {
        /** Blocks into the wall of a massif, negative outside it. */
        float in = -999.0f;
        /** Blocks past the edge of a sunken basin, negative on the plateau. */
        float basin;
        /** Blocks beyond the fault on the thrown up side (from -2 on), and how far the block moved (0..1). */
        float fault, throwUp;
        /** How far the beds lie above their level place. */
        float dip;
    }

    /**
     * Blocks inside the foot of a massif (negative outside), before the buttresses. Near the coast the massifs stay away, so the land climbs from the beach
     * over the plateau first, and they keep off the rivers, whose valleys would wear their walls down to plain slopes.
     */
    static float core(NoiseGenerator n, float fx, float fz, float region, float coast, float bank) {
        float c = 290.0f * (n.noise2(fx / 380.0f + 41.0f, fz / 380.0f - 87.0f) + 0.02f) + 330.0f * (region - 0.40f);
        c = Math.min(c, 640.0f * (region - 0.35f));
        c = Math.min(c, coast - 175.0f);
        c = Math.min(c, (bank - 130.0f) * (1.0f + 4.0f * smooth(200.0f, 320.0f, bank)));
        return c < 34.0f ? c : 34.0f + (c - 34.0f) * 0.22f; // the gullies reach through to the middle of a wide one
    }

    /** How far the beds lie above their level place at a column: they dip across the land and wave a little. */
    static float dip(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 420.0f - 9.0f, wz / 420.0f + 27.0f) * 15.0f + n.noise2(wx / 85.0f + 3.0f, wz / 85.0f + 71.0f) * 2.6f;
    }

    /** The bed coordinate of a height: whole numbers are the seams between the beds, which are of uneven thickness. */
    static float bed(NoiseGenerator n, float y, float dip) {
        float s = y + dip;
        return (s + 2.6f * n.noise2(s / 21.0f + 5.0f, 0.5f)) / BED;
    }

    /** Blocks past the edge of a sunken basin (negative on the plateau). */
    static float basin(NoiseGenerator n, int wx, int wz, float fx, float fz, float region, float core, float bank) {
        float b = 150.0f * (n.noise2(fx / 210.0f - 63.0f, fz / 210.0f + 19.0f) - 0.27f);
        b = Math.min(b, -0.8f * (core + 58.0f)); // none under a massif or its apron
        b = Math.min(b, Math.min(640.0f * (region - 0.27f), 0.8f * (bank - 85.0f))); // nor at the edge of the biome or in a river valley
        return b + n.noise2(wx / 24.0f + 8.0f, wz / 24.0f - 2.0f) * 4.0f + n.noise2(wx / 7.5f - 31.0f, wz / 7.5f + 6.0f) * 1.7f;
    }

    /** Blocks beyond the fault on the thrown up side; negative on the side that stayed down. */
    static float fault(NoiseGenerator n, int wx, int wz) {
        return 190.0f * n.noise2(wx / 270.0f + 137.0f, wz / 270.0f - 55.0f) + n.noise2(wx / 34.0f - 4.0f, wz / 34.0f + 15.0f) * 5.0f;
    }

    /** x to the power of 1.5, exact in every bit on the CPU and the GPU (which {@code pow} is not). */
    private static float pow15(float x) {
        return (float) (x * Math.sqrt(x));
    }

    /** |x| with a round bottom, so what lies between two buttresses is a trough and not a slit. */
    private static float trough(float x) {
        float a = Math.abs(x);
        return a < 0.10f ? (a * a / 0.10f + 0.10f) * 0.5f : a;
    }

    /** 0..1 with a round shoulder at 1, so a buttress has no edge where it is widest. */
    private static float round(float x) {
        return x >= 1.0f ? 1.0f : x * (2.0f - x);
    }

    /**
     * Height above the sea level of a column of the Highland Savanna. {@code region} is {@link TerraTerrain#highlandRegion} times
     * {@link TerraTerrain#highlandRoom}, {@code coast} the distance to the coast, {@code bank} the one to the next river, {@code out} takes what the paint
     * wants to know (null for the terrain alone).
     */
    static float height(NoiseGenerator n, int wx, int wz, float region, float coast, float bank, Ground out) {
        float fx = TerraTerrain.warpX(n, wx, wz, 0.0021f, 46.0f);
        float fz = TerraTerrain.warpZ(n, wx, wz, 0.0021f, 46.0f);
        float core = core(n, fx, fz, region, coast, bank);
        float plateau = 18.0f + n.noise2(fx / 170.0f + 2.0f, fz / 170.0f - 6.0f) * 4.0f + n.noise2(wx / 44.0f, wz / 44.0f + 9.0f) * 1.8f;

        // sunken basins: two steps down, the floor broken by low mounds, a kerb of rock along the foot
        float basin = basin(n, wx, wz, fx, fz, region, core, bank);
        if (out != null) out.basin = basin;
        if (basin > 0.0f) {
            float mounds = Math.max(0.0f, n.noise2(wx / 13.0f - 77.0f, wz / 13.0f + 33.0f)) * 4.4f;
            float bottom = 9.0f + n.noise2(wx / 60.0f, wz / 60.0f) * 1.2f + mounds * smooth(12.0f, 20.0f, basin)
                    + 1.8f * (smooth(9.0f, 10.5f, basin) - smooth(12.5f, 15.0f, basin));
            float down = 0.55f * smooth(0.0f, 2.0f, basin) + 0.45f * smooth(4.0f, 6.0f, basin);
            plateau = lerp(plateau, Math.min(plateau, bottom), down);
        }
        if (core < -150.0f) return plateau;

        // buttresses: round lobes with troughs between them, in two sizes, and the ribs of the walls, which run from the foot to the top
        float big = round(trough(n.noise2(fx / 165.0f + 19.0f, fz / 165.0f + 44.0f)) * 2.0f);
        float lesser = round(trough(n.noise2(fx / 62.0f - 13.0f, fz / 62.0f + 7.0f)) * 2.0f);
        float lobes = 56.0f * (big - 0.62f) + 26.0f * (lesser - 0.62f);
        float ribs = n.noise2(wx / 17.0f + 90.0f, wz / 17.0f - 21.0f) * 3.0f + n.noise2(wx / 6.5f - 66.0f, wz / 6.5f + 48.0f) * 1.7f;

        // the apron: grassy slopes that steepen toward the walls
        float land = plateau + 27.0f * pow15(Math.max(0.0f, Math.min(1.0f, (core + 0.45f * lobes + 72.0f) / 84.0f)));

        // low outcrops on the way up: soft ledges in patches
        float ledges = smooth(0.34f, 0.54f, n.noise2(wx / 64.0f + 33.0f, wz / 64.0f + 12.0f)) * smooth(-100.0f, -70.0f, core);
        if (ledges > 0.0f) {
            float s = land / 4.0f + n.noise2(wx / 60.0f, wz / 60.0f - 5.0f) * 1.2f;
            float part = s - (float) Math.floor(s);
            land += (smooth(0.45f, 1.0f, part) - part) * 4.0f * ledges;
        }

        // hollows bitten out of the walls
        float hollow = 36.0f * smooth(0.24f, 0.50f, n.noise2(fx / 46.0f - 45.0f, fz / 46.0f - 28.0f)) * (1.0f - smooth(30.0f, 60.0f, core + lobes));
        float in = core + lobes - hollow + ribs;
        if (out != null) out.in = in;
        if (in <= 0.0f) return land;
        float inside = in < 4.0f ? in * in / 8.0f : in - 2.0f; // the foot of a wall runs out into the slope below it

        // the wall: steep low down and rounding off at the top, of another height and steepness from buttress to buttress
        float tall = 47.0f + 10.0f * n.noise2(fx / 310.0f + 6.0f, fz / 310.0f + 51.0f) + 15.0f * n.noise2(fx / 140.0f - 23.0f, fz / 140.0f + 60.0f);
        float t = Math.min(1.0f, inside / (WALL + 18.0f * n.noise2(fx / 190.0f + 73.0f, fz / 190.0f - 36.0f)));
        float wall = tall * (1.0f - pow15(1.0f - t));

        // a block thrown up along a fault: a steep wall on one side, a long slope back on the other
        float f = fault(n, wx, wz);
        if (f > -2.0f && f < 130.0f) {
            float throwUp = smooth(-0.05f, 0.25f, n.noise2(wx / 130.0f - 7.0f, wz / 130.0f - 118.0f)) * smooth(10.0f, 40.0f, in) * (1.0f - Math.max(0.0f, f) / 130.0f);
            if (out != null) {
                out.fault = f;
                out.throwUp = throwUp;
            }
            wall += 30.0f * throwUp * smooth(0.0f, 4.0f, f);
        }
        float top = land + wall + n.noise2(wx / 75.0f - 5.0f, wz / 75.0f + 23.0f) * 3.0f * t;

        // the beds: a grassy ledge, then a steep wall with a round top edge
        float q = bed(n, top, dip(n, wx, wz));
        float at = q - (float) Math.floor(q);
        float climbed = 0.08f * at + 0.92f * round(Math.max(0.0f, (at - 0.52f) / 0.48f));
        float strength = 0.75f + 0.25f * smooth(-0.35f, 0.35f, n.noise2(wx / 90.0f + 27.0f, wz / 90.0f - 14.0f));
        return top + (climbed - at) * BED * strength * smooth(0.0f, 10.0f, in);
    }

    /** What the paint needs to know about a column. */
    static Ground ground(TerraBiomeSource biomes, NoiseGenerator n, int wx, int wz) {
        Ground g = new Ground();
        float coast = biomes.coastDistanceAt(wx, wz);
        float region = TerraTerrain.highlandRegion(n, wx, wz) * TerraTerrain.highlandRoom(n, wx, wz, (float) biomes.getClimateTemp(wx, wz));
        height(n, wx, wz, region, Float.isNaN(coast) ? Float.MAX_VALUE : coast, TerraRivers.at(n, biomes.getContinents(), wx, wz).bank(), g);
        g.dip = dip(n, wx, wz);
        return g;
    }
}
