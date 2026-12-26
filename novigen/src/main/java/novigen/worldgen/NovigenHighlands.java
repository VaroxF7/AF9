package novigen.worldgen;

import static novigen.worldgen.NovigenTerrain.lerp;
import static novigen.worldgen.NovigenTerrain.smooth;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import novigen.util.NoiseGenerator;

/**
 * The Highland Savanna, which took the place of the Badlands: a rolling savanna plateau with sunken red basins behind white escarpments, and in the
 * middle of it massifs of white terracotta. A massif stands on a grassy apron and is built of thick beds, each a sheer wall of flat plates with a level
 * grassy shelf on top, split by gullies into buttresses with a flat to domed top; here and there a block of it is thrown up along a fault and shows a sheer
 * wall of plain terracotta on that side.
 *
 * Nothing in it is smaller than a plate: no noise finer than about 25 blocks touches the height, a bed climbs from shelf to shelf in one face without loose
 * columns between, and the massifs are laid out on squares of three blocks. Janne found the first version, with fluted walls, far too rugged.
 *
 * This class is its terrain: {@link #height} is called by {@link NovigenTerrain#computeHeightF} and mirrored line for line in {@code terrain_parts.cl}. What
 * lies and grows on it is {@link NovigenHighlandsGround}. See {@code docs/novigen-highland-savanna.md} for the measures it was built from.
 */
public final class NovigenHighlands {

    private NovigenHighlands() {}

    public static final String ID = "novigen:highland_savanna";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(NovigenColumns.biomeId(biome));
    }

    // ------------------------------------------------------------------------------------------------------------ terrain

    /** Distance over which the wall of a massif climbs from the apron to the top. */
    static final float WALL = 57.0f;
    /** Thickness of a rock bed. */
    static final float BED = 11.0f;
    /** Width of the shelf halfway down the wall of a sunken basin. */
    static final float SHELF = 4.5f;
    /** Width of the flat plates the walls are built of, and how much of a plate stands still. */
    static final float PLATE = 15.0f, FACET = 0.4f;
    /** The massifs are laid out on squares of this many blocks, so no part of a wall is thinner. */
    static final int SQUARE = 3;

    /** What {@link #height} finds out about a column, for the paint. */
    static final class Ground {
        /** Blocks into a massif, negative on the land around it. */
        float in = -999.0f;
        /** Blocks past the edge of a sunken basin, negative on the plateau. */
        float basin;
        /** Blocks beyond the fault on the thrown up side (down to -4 on the other), and how far the block moved (0..1). */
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
        b = Math.min(b, -0.8f * (core + 84.0f)); // none under a massif or its apron
        b = Math.min(b, Math.min(640.0f * (region - 0.27f), 0.8f * (bank - 85.0f))); // nor at the edge of the biome or in a river valley
        return b + n.noise2(wx / 31.0f + 8.0f, wz / 31.0f - 2.0f) * 4.0f;
    }

    /** Blocks beyond the fault on the thrown up side; negative on the side that stayed down. */
    static float fault(NoiseGenerator n, int wx, int wz) {
        return 190.0f * n.noise2(wx / 270.0f + 137.0f, wz / 270.0f - 55.0f) + n.noise2(wx / 38.0f - 4.0f, wz / 38.0f + 15.0f) * 5.0f;
    }

    /** x to the power of 1.5, exact in every bit on the CPU and the GPU (which {@code pow} is not). */
    private static float pow15(float x) {
        return (float) (x * Math.sqrt(x));
    }

    /** |x| with a round bottom, so a gully between two buttresses is a trough and not a slit. */
    private static float bowl(float x) {
        float a = Math.abs(x);
        return a < 0.16f ? (a * a / 0.16f + 0.16f) * 0.5f : a;
    }

    /** A coordinate that stands nearly still over most of a {@link #PLATE} and then hurries on: walls laid out on it are flat plates and not curves. */
    private static float plate(float v) {
        float q = v / PLATE, i = (float) Math.floor(q), f = q - i;
        float g = Math.max(0.0f, Math.min(1.0f, (f - 0.5f) / 0.36f + 0.5f));
        return PLATE * (i + f + (g - f) * FACET);
    }

    /** One bed of rock, {@code part} from its foot (0) to the foot of the next one (1): a shelf that hardly climbs, then a sheer face with nothing in between. */
    private static float shelf(float part, float face) {
        return part < face ? 0.06f * part / face : 1.0f;
    }

    /** The rolling grass land over the sea. */
    private static float plateau(NoiseGenerator n, int wx, int wz, float fx, float fz) {
        return 18.0f + n.noise2(fx / 170.0f + 2.0f, fz / 170.0f - 6.0f) * 4.0f + n.noise2(wx / 44.0f, wz / 44.0f + 9.0f) * 1.8f;
    }

    /** The apron of a massif: a grassy slope up to its walls. */
    private static float apron(float core) {
        return 22.0f * smooth(-104.0f, 30.0f, core);
    }

    /**
     * Height above the sea level of a column of the Highland Savanna. {@code region} is {@link NovigenTerrain#highlandRegion}, {@code room}
     * {@link NovigenTerrain#highlandRoom}, {@code coast} the distance to the coast, {@code bank} the one to the next river, {@code out} takes what the paint
     * wants to know (null for the terrain alone).
     */
    static float height(NoiseGenerator n, int wx, int wz, float region, float room, float coast, float bank, Ground out) {
        float fx = NovigenTerrain.warpX(n, wx, wz, 0.0021f, 46.0f);
        float fz = NovigenTerrain.warpZ(n, wx, wz, 0.0021f, 46.0f);
        float core = core(n, fx, fz, region * room, coast, bank);
        float land = plateau(n, wx, wz, fx, fz);

        // sunken basins: two sheer steps down with a shelf between them, the floor broken by broad mounds
        float basin = basin(n, wx, wz, fx, fz, region * room, core, bank);
        if (out != null) out.basin = basin;
        if (basin > 0.0f) {
            float mounds = Math.max(0.0f, n.noise2(wx / 24.0f - 77.0f, wz / 24.0f + 33.0f)) * 4.0f;
            float bottom = 9.0f + n.noise2(wx / 60.0f, wz / 60.0f) * 1.2f + mounds * smooth(4.0f, 12.0f, basin);
            float down = basin > SHELF ? 1.0f : 0.55f;
            land = lerp(land, Math.min(land, bottom), down);
        }
        if (core < -150.0f) return land;
        land += apron(core);

        // low outcrops on the way up: steps of three to four blocks, in patches
        float ledges = smooth(0.34f, 0.54f, n.noise2(wx / 64.0f + 33.0f, wz / 64.0f + 12.0f)) * smooth(-100.0f, -70.0f, core);
        if (ledges > 0.0f) {
            float s = land / 4.2f + n.noise2(wx / 70.0f, wz / 70.0f - 5.0f) * 1.2f;
            float part = s - (float) Math.floor(s);
            land += (shelf(part, 0.80f) - part) * 4.2f * ledges;
        }

        // from here on everything belongs to the square the column lies in, so a massif is built of flat pieces three blocks wide and more
        int sx = Math.floorDiv(wx, SQUARE) * SQUARE, sz = Math.floorDiv(wz, SQUARE) * SQUARE;
        fx = NovigenTerrain.warpX(n, sx, sz, 0.0021f, 46.0f);
        fz = NovigenTerrain.warpZ(n, sx, sz, 0.0021f, 46.0f);
        float px = plate(fx), pz = plate(fz);
        core = core(n, px, pz, NovigenTerrain.highlandRegion(n, sx, sz) * room, coast, bank);

        // buttresses: lobes with gullies between them, in two sizes, and hollows bitten out of the walls
        float big = Math.min(1.0f, bowl(n.noise2(px / 165.0f + 19.0f, pz / 165.0f + 44.0f)) * 2.3f);
        float lesser = Math.min(1.0f, bowl(n.noise2(px / 68.0f - 13.0f, pz / 68.0f + 7.0f)) * 2.4f);
        float lobes = 50.0f * (big - 0.62f) + 20.0f * (lesser - 0.62f);
        float hollow = 22.0f * smooth(0.26f, 0.62f, n.noise2(px / 46.0f - 45.0f, pz / 46.0f - 28.0f)) * (1.0f - smooth(24.0f, 48.0f, core + lobes));
        float in = core + lobes - hollow;
        if (in <= 0.0f) return land;

        // the wall: steep at the foot and rounding off at the top, of another height and steepness from buttress to buttress
        float tall = 52.0f + 10.0f * n.noise2(px / 310.0f + 6.0f, pz / 310.0f + 51.0f) + 15.0f * n.noise2(px / 140.0f - 23.0f, pz / 140.0f + 60.0f);
        float t = Math.min(1.0f, in / (WALL + 18.0f * n.noise2(px / 190.0f + 73.0f, pz / 190.0f - 36.0f)));
        float wall = tall * (1.0f - pow15(1.0f - t));

        // a block thrown up along a fault: a sheer wall on one side, a long slope back on the other
        float f = fault(n, sx, sz);
        if (f > -4.0f && f < 130.0f) {
            float throwUp = smooth(-0.05f, 0.25f, n.noise2(sx / 130.0f - 7.0f, sz / 130.0f - 118.0f)) * smooth(10.0f, 40.0f, in) * (1.0f - Math.max(0.0f, f) / 130.0f);
            if (out != null) {
                out.fault = f;
                out.throwUp = throwUp;
            }
            if (f > 0.0f) wall += 30.0f * throwUp;
        }
        float top = plateau(n, sx, sz, fx, fz) + apron(core) + wall + n.noise2(sx / 75.0f - 5.0f, sz / 75.0f + 23.0f) * 3.0f * t;

        // the beds: a level shelf, then a sheer face; the lowest one comes out of the apron where it is higher
        float q = bed(n, top, dip(n, sx, sz));
        float at = q - (float) Math.floor(q);
        float strength = 0.90f + 0.10f * smooth(-0.35f, 0.35f, n.noise2(sx / 90.0f + 27.0f, sz / 90.0f - 14.0f));
        top += (shelf(at, 0.82f) - at) * BED * strength;
        if (top <= land) return land;
        if (out != null) out.in = in;
        return top;
    }

    /** What the paint needs to know about a column. */
    static Ground ground(NovigenBiomeSource biomes, NoiseGenerator n, int wx, int wz) {
        Ground g = new Ground();
        float coast = biomes.coastDistanceAt(wx, wz);
        float region = NovigenTerrain.highlandRegion(n, wx, wz), room = NovigenTerrain.highlandRoom(n, wx, wz, (float) biomes.getClimateTemp(wx, wz));
        height(n, wx, wz, region, room, Float.isNaN(coast) ? Float.MAX_VALUE : coast, NovigenRivers.at(n, biomes.getContinents(), wx, wz).bank(), g);
        g.dip = dip(n, wx, wz);
        return g;
    }
}
