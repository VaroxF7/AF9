package novigen.worldgen;

import novigen.config.NovigenConfig;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;

/**
 * Shared heightfield maths for {@link NovigenChunkGenerator} and {@link NovigenBiomeSource}.
 *
 * <p>Terrain is built the way GT:NH's Novigen builds it: a large-scale mountain mask selects ranges, and inside a
 * range the height is made of ridged noise at several scales (so peaks, shoulders and spurs differ), on top of
 * rolling hills whose roughness itself varies across the map, so flat plains sit next to hilly country.
 * Rivers meander through multi-scale domain warps with gradient-normalized channel widths, gentle valley
 * shoulders, and mountain-range parting so rivers never carve sheer vertical gorges through peaks.
 */
public final class NovigenTerrain {

    private NovigenTerrain() {}

    static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    /** Quintic smoothstep: like {@link #smooth} but with zero first and second derivative at both ends. */
    static float smoother(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Domain-warped 2D coordinates reused by several features. */
    static float warpX(NoiseGenerator n, int wx, int wz, float scale, float amp) {
        return wx + n.noise2(wx * scale + 713.0f, wz * scale - 291.0f) * amp;
    }

    static float warpZ(NoiseGenerator n, int wx, int wz, float scale, float amp) {
        return wz + n.noise2(wx * scale - 1337.0f, wz * scale + 4021.0f) * amp;
    }

    /** 0..1, how much a column belongs to a mountain range (shared with the biome source). */
    public static float mountainMask(NoiseGenerator n, int wx, int wz) {
        NovigenColumnCache.Area area = NovigenColumnCache.area(n, wx, wz);
        if (area == null) return NovigenMountains.mountainMask(n, wx, wz);
        int at = NovigenColumnCache.at(wx, wz);
        float mask = area.mountainMask[at];
        if (mask != mask) area.mountainMask[at] = mask = NovigenMountains.mountainMask(n, wx, wz);
        return mask;
    }

    /**
     * 0..1: how much a column belongs to a canyon region (stepped terracotta mesas cut by winding gorges, after Novigen's
     * TerrainCanyon). Domain-warped so boundaries meander naturally instead of forming straight lines.
     */
    public static float canyonMask(NoiseGenerator n, int wx, int wz) {
        float cx = warpX(n, wx, wz, 0.0022f, 160.0f);
        float cz = warpZ(n, wx, wz, 0.0022f, 160.0f);
        cx += n.noise2(wx * 0.018f + 19.0f, wz * 0.018f - 43.0f) * 28.0f;
        cz += n.noise2(wx * 0.018f - 71.0f, wz * 0.018f + 91.0f) * 28.0f;
        float region = smooth(0.24f, 0.62f, n.noise2(cx / 900.0f + 300.0f, cz / 900.0f - 700.0f));
        return region * (1.0f - smooth(0.02f, 0.45f, mountainMask(n, wx, wz)));
    }

    /**
     * {@link #canyonMask(NoiseGenerator, int, int)} limited to warm and hot climates: mesas and gorges belong with badlands, so a cold or
     * temperate region never gets canyon terrain (the biome layer already only places badlands in the warm band).
     */
    public static float canyonMask(NoiseGenerator n, int wx, int wz, double temp) {
        float climate = smooth(0.26f, 0.38f, (float) temp); // hot only: no badlands or mesas outside the hot band
        if (climate <= 0.0f) return 0.0f;
        return canyonMask(n, wx, wz) * climate;
    }

    /** Canyon height above sea level for a column: terraced mesas separated by gorges, with a river on the floor. */
    static float canyonHeight(NoiseGenerator n, int wx, int wz, int seaLevel) {
        float fx = warpX(n, wx, wz, 0.0016f, 60.0f);
        float fz = warpZ(n, wx, wz, 0.0016f, 60.0f);
        // q: 0 along winding gorge floors, 1 on the mesa tops (about 40 blocks of wall in between)
        float q = Math.min(1.0f, Math.abs(n.noise2((fx + 2000.0f) / 260.0f, (fz - 900.0f) / 260.0f)) * 3.2f);
        float r = Math.max(-6.0f, Math.min(6.0f, n.noise2(wx / 70.0f, wz / 70.0f) * 50.0f));
        float b = (14.0f + r) * q;
        float hn = n.noise2(wx / 12.0f, wz / 12.0f) * 0.5f;
        if (b > 0.0f) {
            b += hn * Math.min(b, 6.0f);
        }
        float total = 0.0f;
        float[] steps = {4.0f, 10.0f, 15.5f};
        for (float s : steps) {
            if (b > s && q > 0.55f + s * 0.012f + hn * 0.2f) {
                total += Math.min(b - s, 0.5f) * 13.0f;
            }
        }
        float h = seaLevel + 6.0f + b + total;
        // Winding river on the gorge floor
        float channel = 1.0f - smooth(0.06f, 0.13f, q);
        return lerp(h, seaLevel - 2.5f, channel);
    }

    static float riverField(NoiseGenerator n, float wx, float wz) {
        float rx = wx
                + n.noise2(wx * 0.00055f + 11.3f, wz * 0.00055f - 7.1f) * 210.0f
                + n.noise2(wx * 0.0017f - 3.7f, wz * 0.0017f + 19.2f) * 65.0f;
        float rz = wz
                + n.noise2(wx * 0.00055f - 23.1f, wz * 0.00055f + 14.8f) * 210.0f
                + n.noise2(wx * 0.0017f + 8.9f, wz * 0.0017f - 12.4f) * 65.0f;
        // Meanders and kinks on top of the long sweeps, so the course is a winding, uneven line and not a smooth curve
        rx += n.noise2(wx * 0.011f + 41.0f, wz * 0.011f - 17.0f) * 20.0f + n.noise2(wx * 0.04f - 5.0f, wz * 0.04f + 9.0f) * 3.0f;
        rz += n.noise2(wx * 0.011f - 29.0f, wz * 0.011f + 53.0f) * 20.0f + n.noise2(wx * 0.04f + 13.0f, wz * 0.04f - 21.0f) * 3.0f;
        return n.noise2((rx + 4096.0f) * 0.0011f, (rz - 4096.0f) * 0.0011f);
    }

    /** Approximate true horizontal distance in blocks to the nearest river centreline (gradient-normalized). */
    static float riverBlockDistance(NoiseGenerator n, int wx, int wz) {
        NovigenColumnCache.Area area = NovigenColumnCache.area(n, wx, wz);
        if (area == null) return riverBlockDistance(n, wx, wz, riverField(n, wx, wz), riverField(n, wx + 6.0f, wz), riverField(n, wx - 6.0f, wz), riverField(n, wx, wz + 6.0f), riverField(n, wx, wz - 6.0f));
        int at = NovigenColumnCache.at(wx, wz);
        float distance = area.riverDistance[at];
        if (distance != distance) {
            area.riverDistance[at] = distance = riverBlockDistance(n, wx, wz, riverFieldAt(n, wx, wz), riverFieldAt(n, wx + 6, wz), riverFieldAt(n, wx - 6, wz), riverFieldAt(n, wx, wz + 6), riverFieldAt(n, wx, wz - 6));
        }
        return distance;
    }

    /** {@link #riverField} of a whole column, which the columns six blocks around ask for as well */
    private static float riverFieldAt(NoiseGenerator n, int wx, int wz) {
        NovigenColumnCache.Area area = NovigenColumnCache.area(n, wx, wz);
        if (area == null) return riverField(n, wx, wz);
        int at = NovigenColumnCache.at(wx, wz);
        float field = area.riverField[at];
        if (field != field) area.riverField[at] = field = riverField(n, wx, wz);
        return field;
    }

    private static float riverBlockDistance(NoiseGenerator n, int wx, int wz, float v, float vx1, float vx0, float vz1, float vz0) {
        float gx = (vx1 - vx0) / 12.0f;
        float gz = (vz1 - vz0) / 12.0f;
        float grad = (float) Math.hypot(gx, gz);
        float d = Math.abs(v) / Math.max(0.00055f, grad);
        // Ragged banks: the water's edge wanders by a couple of blocks instead of following a clean curve
        d += n.noise2(wx / 9.0f + 61.0f, wz / 9.0f - 23.0f) * 0.9f + n.noise2(wx / 3.7f - 8.0f, wz / 3.7f + 44.0f) * 0.3f;
        return Math.max(0.0f, d);
    }

    /** 0..1: how much a river opens into a pool here (wide, slow water with gravel islands). */
    public static float riverPool(NoiseGenerator n, int wx, int wz) {
        return smooth(0.5f, 0.8f, n.noise2(wx / 90.0f + 5.0f, wz / 90.0f + 31.0f) * 0.5f + 0.5f);
    }

    /** Distance to the river centreline in units of the local half-width: below 1 is open water, 1 to about 2.5 is bank. */
    public static float riverEdgeT(NoiseGenerator n, int wx, int wz) {
        return riverBlockDistance(n, wx, wz) / riverHalfWidth(n, wx, wz);
    }

    /**
     * Half-width of the water channel in blocks: very changeable, about 2.5 in a tight reach to 14 in a broad one, with
     * pools up to ~20. Several noise scales (a regional base, a reach-to-reach swing and a fast pinch/swell) so the
     * river is never a constant-width ribbon.
     */
    static float riverHalfWidth(NoiseGenerator n, int wx, int wz) {
        NovigenColumnCache.Area area = NovigenColumnCache.area(n, wx, wz);
        if (area == null) return riverHalfWidthOf(n, wx, wz);
        int at = NovigenColumnCache.at(wx, wz);
        float width = area.riverHalfWidth[at];
        if (width != width) area.riverHalfWidth[at] = width = riverHalfWidthOf(n, wx, wz);
        return width;
    }

    private static float riverHalfWidthOf(NoiseGenerator n, int wx, int wz) {
        float region = n.noise2(wx / 520.0f + 99.0f, wz / 520.0f) * 0.5f + 0.5f;
        float base = 3.0f + 6.5f * region;
        float reach = 0.45f + 1.05f * (n.noise2(wx / 150.0f - 17.0f, wz / 150.0f + 43.0f) * 0.5f + 0.5f);
        float along = 0.7f + 0.6f * (n.noise2(wx / 38.0f + 13.0f, wz / 38.0f - 71.0f) * 0.5f + 0.5f);
        return base * reach * along + riverPool(n, wx, wz) * 5.0f;
    }

    /**
     * Depth of the water in the middle of the channel in blocks, 1 to 8: mostly shallow runs and riffles, with deeper
     * holes and pools. Slow noise along the course plus the pool field, so it changes gradually and naturally.
     */
    static float riverMaxDepth(NoiseGenerator n, int wx, int wz) {
        float t = n.noise2(wx / 95.0f + 29.0f, wz / 95.0f - 53.0f) * 0.5f + 0.5f;
        float f = n.noise2(wx / 31.0f - 7.0f, wz / 31.0f + 11.0f) * 0.5f + 0.5f;
        float d = 1.0f + 5.5f * (float) Math.pow(t, 1.5) + 1.5f * f + riverPool(n, wx, wz) * 2.0f;
        return Math.max(1.0f, Math.min(8.0f, d));
    }

    /**
     * 0..1: 1 where a surface river channel runs (and the surface should be water), 0 elsewhere. Inside tall
     * mountain ranges the river passes through subterranean tunnels instead, keeping mountain biomes intact on top.
     */
    public static float riverChannel(NoiseGenerator n, int wx, int wz) {
        if (riverBlockDistance(n, wx, wz) >= riverHalfWidth(n, wx, wz)) {
            return 0.0f;
        }
        return mountainMask(n, wx, wz) > 0.22f ? 0.0f : 1.0f;
    }

    /**
     * Mountain cave river: upper-bound normalised distance from the centreline (< 1 inside the widest tunnel/chamber
     * envelope; exact portal/chamber width is computed per column in {@link NovigenColumns#carveMountainRiver}).
     */
    public static float mountainRiverDistance(NoiseGenerator n, int wx, int wz) {
        float baseW = Math.max(7.5f, riverHalfWidth(n, wx, wz) * 1.35f);
        float maxW = baseW + 6.0f + caveChamber(n, wx, wz) * 20.0f;
        return riverBlockDistance(n, wx, wz) / maxW;
    }

    /**
     * 0..1: how far a river may pass through the mountain at this spot. Only about half of the massifs let a river through (a slow noise with
     * cells of several hundred blocks, so a whole massif is either passable or not; the others end the river at their foot like a spring), and
     * only from the flanks inwards ({@code mountainMask} 0.16 to 0.30), so low hills and plains keep their surface rivers and never get a tunnel.
     * The tunnel narrows to nothing as this falls to 0, so a passage closes like a natural sump. Pure function of the position (noise only): the
     * real chunks, SeedGen and the carver agree.
     */
    public static float riverTunnelGate(NoiseGenerator n, int wx, int wz) {
        float passage = smooth(0.0f, 0.30f, n.noise2(wx / 820.0f + 617.0f, wz / 820.0f - 233.0f));
        if (passage <= 0.0f) return 0.0f;
        return passage * smooth(0.16f, 0.30f, mountainMask(n, wx, wz));
    }

    /** 0..1: how much the mountain river cave opens into a wide vaulted chamber here (with natural stone pillars). */
    public static float caveChamber(NoiseGenerator n, int wx, int wz) {
        float macro = n.noise2(wx / 145.0f + 211.0f, wz / 145.0f - 389.0f) * 0.5f + 0.5f;
        float mid = n.noise2(wx / 64.0f - 97.0f, wz / 64.0f + 151.0f) * 0.5f + 0.5f;
        return smooth(0.22f, 0.78f, macro * 0.68f + mid * 0.32f);
    }

    /** Underground river field: <1 inside a channel (value = normalised distance from the centreline). */
    public static float undergroundRiverDistance(NoiseGenerator n, int wx, int wz) {
        float rx = warpX(n, wx, wz, 0.0034f, 140.0f);
        float rz = warpZ(n, wx, wz, 0.0034f, 140.0f);
        float v = Math.abs(n.noise2((rx - 9000) * 0.0036f, (rz + 6500) * 0.0036f));
        return v / 0.045f;
    }

    /** Floor Y of the underground river at this column. */
    public static int undergroundRiverFloor(NoiseGenerator n, int wx, int wz) {
        float v = n.noise2(wx / 1100.0f - 31.0f, wz / 1100.0f + 57.0f);
        return Math.round(-6.0f + v * 26.0f);
    }

    /** Blocks added to the coast distance so the coastline has dents, bays and points (shared with the biome source). */
    public static float coastRagged(NoiseGenerator n, int wx, int wz) {
        // Real coasts differ in character: hard rock (headlands, sharp points, zigzag inlets) next to soft sandy stretches (long smooth arcs
        // and pocket beaches). The regional cliff noise decides: it roughens the 46 and 15 block octaves and adds a spiky ridged octave on
        // hard coasts and calms them on soft ones. The two big octaves (bays and headlands) stay as they were.
        float rug = smooth(0.02f, 0.32f, cliffNoise(n, wx, wz));
        float fine = 0.55f + 1.9f * rug;
        float spike = 1.0f - Math.abs(n.noise2(wx / 29.0f + 61.0f, wz / 29.0f - 83.0f));
        return n.noise2(wx / 420.0f - 53.0f, wz / 420.0f + 91.0f) * 42.0f
                + n.noise2(wx / 150.0f + 31.0f, wz / 150.0f - 17.0f) * 24.0f
                + n.noise2(wx / 46.0f - 7.0f, wz / 46.0f + 23.0f) * 12.0f * fine
                + n.noise2(wx / 15.0f + 3.0f, wz / 15.0f - 41.0f) * 4.0f * fine
                + (spike * spike - 0.5f) * 18.0f * rug
                - coastNotch(n, wx, wz);
    }

    /**
     * Blocks the coast is pushed to sea along narrow clefts: coves and inlets about 10 to 25 blocks wide that cut up to 20 blocks into the land
     * from the shore, only along some stretches of coast (a regional mask) so most of the coast stays as it was. The clefts follow the ridges of a
     * noise field (where its value is near zero), so they are thin, winding lines; only the part within 20 blocks of the shore matters, so they
     * show as notches in the coastline and do not run inland. Mirrored in terrain_parts.cl (nov_coast_notch).
     */
    static float coastNotch(NoiseGenerator n, int wx, int wz) {
        float line = 1.0f - Math.abs(n.noise2(wx / 52.0f + 19.0f, wz / 52.0f - 61.0f));
        float where = smooth(-0.1f, 0.4f, n.noise2(wx / 300.0f - 13.0f, wz / 300.0f + 37.0f));
        return 20.0f * smooth(0.86f, 0.96f, line) * where;
    }


    /**
     * Signed distance in blocks from the nearest archipelago island's shore at this column: positive inland, negative at
     * sea, and a large negative number where no archipelago lies. Islands come from domain-warped, three-scale noise gated
     * by a slow "archipelago region" mask: where the mask is strong the threshold drops, so regions hold few small islets
     * at their edges and big islands with lagoons and bays at their heart, in clusters with open water between. Pure
     * function of (noise, x, z): shared by the terrain, the biome source and SeedGen.
     */
    /** 0..1: how much the archipelago region lies here (the cluster mask of {@link #islandField}). */
    static float islandCluster(NoiseGenerator n, int wx, int wz) {
        return smooth(0.34f, 0.72f, n.noise2(wx / 1500.0f + 411.0f, wz / 1500.0f - 173.0f) * 0.5f + 0.5f);
    }

    public static float islandField(NoiseGenerator n, int wx, int wz) {
        float region = n.noise2(wx / 1500.0f + 411.0f, wz / 1500.0f - 173.0f) * 0.5f + 0.5f;
        float cluster = smooth(0.34f, 0.72f, region);
        if (cluster <= 0.02f) {
            return -9999.0f;
        }
        // Round blobs (see blobIslandField), larger where the archipelago region is strong, in the field's old units (0.3 blocks per unit)
        float variety = n.noise2(wx / 520.0f - 63.0f, wz / 520.0f + 207.0f) * 0.5f + 0.5f;
        float blob = blobIslandField(n, wx, wz, 1100.0f, 150.0f + 60.0f * variety, 230.0f, 0.4f, 4000.0f);
        if (blob <= -9000.0f) {
            return -9999.0f;
        }
        // In the weak edge of the region the whole field sinks (smoothly, to far below any island at the cluster edge), so a lone islet there
        // shrinks away instead of standing up out of deep water with a cliff of its own
        return blob / 0.3f - 700.0f * (1.0f - smooth(0.02f, 0.70f, cluster));
    }

    /**
     * Vanilla-style open-sea islands: signed distance in blocks from the shore of the nearest island (positive inland, negative at sea, a large negative
     * number far from any). Islands are round blobs (see blobIslandField) in every size from about a hundred blocks across to a few hundred, scattered
     * one by one with open water between, and their outlines are soft and round. The field is scaled to
     * climb about one unit per block, so it is a real distance, and the sea floor and the beach follow it without a step. Pure function of (noise, x, z):
     * shared by the terrain, the biome source and SeedGen.
     */
    public static float openIslandField(NoiseGenerator n, int wx, int wz) {
        return openIslandField(n, islandWarpX(n, wx, wz), islandWarpZ(n, wx, wz));
    }

    private static float islandWarpX(NoiseGenerator n, int wx, int wz) {
        return wx + n.noise2(wx / 260.0f + 83.0f, wz / 260.0f - 29.0f) * 55.0f + n.noise2(wx / 90.0f - 17.0f, wz / 90.0f + 61.0f) * 20.0f
                + n.noise2(wx / 33.0f + 5.0f, wz / 33.0f - 71.0f) * 7.0f;
    }

    private static float islandWarpZ(NoiseGenerator n, int wx, int wz) {
        return wz + n.noise2(wx / 260.0f - 47.0f, wz / 260.0f + 71.0f) * 55.0f + n.noise2(wx / 90.0f + 37.0f, wz / 90.0f - 13.0f) * 20.0f
                + n.noise2(wx / 33.0f - 29.0f, wz / 33.0f + 19.0f) * 7.0f;
    }

    /** {@link #blobIslandField} for the open sea at a warped position, with the islands of a cell remembered */
    private static float openIslandField(NoiseGenerator n, float fx, float fz) {
        int ci = Math.round(fx / OPEN_ISLAND_CELL - 0.5f);
        int cj = Math.round(fz / OPEN_ISLAND_CELL - 0.5f);
        return NovigenColumnCache.openIslands(n, ci, cj, islands -> findIslands(n, ci, cj, OPEN_ISLAND_CELL, 120.0f, OPEN_ISLAND_RANGE, OPEN_ISLAND_EMPTY, 0.0f, islands)).distance(fx, fz, -9999.0f);
    }

    /** the islands of the 3 x 3 cells around one */
    private static void findIslands(NoiseGenerator n, int ci, int cj, float cell, float minR, float rangeR, float empty, float salt, NovigenColumnCache.Islands islands) {
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                int i = ci + di;
                int j = cj + dj;
                float u = n.noise2(i * 37.9f + 501.3f + salt, j * 43.7f - 311.9f) * 0.5f + 0.5f;
                if (u < empty) continue;
                float jx = n.noise2(i * 61.7f + 11.3f + salt, j * 47.3f - 5.9f);
                float jz = n.noise2(i * 53.1f - 207.7f + salt, j * 71.9f + 93.1f);
                float t = (u - empty) / (1.0f - empty);
                islands.add((i + 0.5f + jx * 0.3f) * cell, (j + 0.5f + jz * 0.3f) * cell, minR + t * t * rangeR);
            }
        }
    }

    /**
     * Round blob islands, one per jittered grid cell of {@code cell} blocks: signed distance in blocks from the nearest blob's shore (radius minus
     * distance). A cell holds no island when its random value is under {@code empty}; radius is {@code minR + t*t*rangeR}. The 3x3 cells around the
     * one whose centre is nearest are searched, so the nearest island is found exactly as long as it is within about 0.8 cell of its shore (farther
     * ones may be missed: callers fade the field out below -0.46 cell) and minR + rangeR must stay under 0.4 * cell (a centre is jittered by up to
     * 0.3 cell). Land (positive values) is the same as with the 2x2 cells around the column, which hold every island that covers it. {@code salt} moves the random lookups so
     * two fields never share blobs. The outline is bent by a mild warp, never stretched, so shores have lumps and coves but no long thin shapes.
     */
    static float blobIslandField(NoiseGenerator n, int wx, int wz, float cell, float minR, float rangeR, float empty, float salt) {
        float fx = islandWarpX(n, wx, wz);
        float fz = islandWarpZ(n, wx, wz);
        int ci = Math.round(fx / cell - 0.5f);
        int cj = Math.round(fz / cell - 0.5f);
        NovigenColumnCache.Islands islands = new NovigenColumnCache.Islands(ci, cj);
        findIslands(n, ci, cj, cell, minR, rangeR, empty, salt, islands);
        return islands.distance(fx, fz, -9999.0f);
    }

    static final float OPEN_ISLAND_CELL = 1000.0f;
    /** What the size of an open-sea island varies by, in blocks of radius. */
    private static final float OPEN_ISLAND_RANGE = 280.0f;
    /** Share of grid cells (by the random value u) that hold no island. */
    static final float OPEN_ISLAND_EMPTY = 0.45f;
    /** Blocks of open water kept between an open-sea island and a continent's coast: islands shrink away toward a continent instead of touching it. */
    static final float OPEN_ISLAND_CLEARANCE = 110.0f;

    /** Distance from the coast in blocks where the biome changes from ocean to deep ocean: about 300, wandering by up to 120 so it is no straight line. */
    public static float shallowOceanWidth(NoiseGenerator n, int wx, int wz) {
        return 300.0f + n.noise2(wx / 420.0f + 131.0f, wz / 420.0f - 77.0f) * 90.0f + n.noise2(wx / 130.0f - 9.0f, wz / 130.0f + 45.0f) * 30.0f;
    }

    /** 0..1: how much mountain relief the distance from the coast allows (0 within 60 blocks, 1 from 800). */
    public static float coastFade(float coastDist) {
        return smooth(60.0f, 800.0f, coastDist);
    }

    /**
     * {@link #coastFade(float)} at a column: in the Emerald Mountains region the ranges start to climb a bit nearer the water (full strength
     * from about {@link NovigenMountains#EMERALD_COAST_FULL} blocks instead of 800), so an Emerald range fills the heart of its landmass and is a
     * huge range, not a small knot in the middle. Still nothing within 40 blocks of the coast and still under the build-up profile
     * (NovigenCoastBuildUpTest). The terrain, the slope limiter, the biome layer and the GPU kernels all use this.
     */
    public static float coastFade(NoiseGenerator n, int wx, int wz, float coastDist) {
        float base = coastFade(coastDist);
        if (base >= 1.0f || !NovigenConfig.tectonicTerrain) return base;
        float eg = NovigenMountains.emeraldRegionWeight(n, wx, wz);
        if (eg <= 0.0f) return base;
        // squared: the tall rugged Emerald peaks must still build up gradually from the coast (NovigenCoastBuildUpTest)
        float em = smooth(NovigenMountains.EMERALD_COAST_NEAR, NovigenMountains.EMERALD_COAST_FULL, coastDist);
        return lerp(base, em * em, eg);
    }

    /**
     * The coast distance the terrain and the biome layer use: the continental coast with its dents and bays, raised by
     * archipelago islands out in the open sea (never right against a continent's own coast).
     */
    /**
     * The continent coast value at a (landmass-offset) position, softened. The field is built from priority-sampled cells and is not continuous
     * where the winning cell changes: the value can jump by hundreds within a block or two, which made a straight cliff of up to 30 blocks on the
     * sea floor, a straight wall where a mountain range meets the sea, and a hard line in the biomes along every such cell edge. Every column takes
     * the average of its own value and a ring of eight samples 40 blocks out, so an edge becomes a ramp (a stair of small steps) over about 80 blocks.
     * The weight of every sample is fixed, so the result is as continuous as the average of its parts, with no switch to trip over, and where the
     * field is smooth it is unchanged (a symmetric average of a straight ramp is the ramp).
     */
    public static float continentValue(ContinentalNoise continents, int lx, int lz) {
        if (CONTINENT_BLUR_OFF) return continents.getValue(lx, lz);
        // The softened field is smooth over many blocks, so it is computed on a 16 block grid (each point costs nine samples of the continent field,
        // whose point and island lookups are behind global locks) and interpolated bilinearly: a column costs four cached lookups instead of nine
        // locked samples, which matters a lot when SeedGen workers and the chunk generator all ask at once.
        int gx = Math.floorDiv(lx, GRID), gz = Math.floorDiv(lz, GRID);
        float fx = (lx - gx * GRID) / (float) GRID, fz = (lz - gz * GRID) / (float) GRID;
        float v00 = gridContinent(continents, gx, gz), v10 = gridContinent(continents, gx + 1, gz);
        float v01 = gridContinent(continents, gx, gz + 1), v11 = gridContinent(continents, gx + 1, gz + 1);
        return (v00 + (v10 - v00) * fx) * (1.0f - fz) + (v01 + (v11 - v01) * fx) * fz;
    }

    private static final boolean CONTINENT_BLUR_OFF = Boolean.getBoolean("novigen.noblur");
    private static final int GRID = 16;
    private static final int CACHE = 8192; // per thread, direct mapped

    private static final class GridCache {
        ContinentalNoise owner;
        final long[] keys = new long[CACHE];
        final float[] vals = new float[CACHE];
        final boolean[] used = new boolean[CACHE];
    }

    private static final ThreadLocal<GridCache> GRID_CACHE = ThreadLocal.withInitial(GridCache::new);

    static float gridContinent(ContinentalNoise continents, int gx, int gz) {
        GridCache c = GRID_CACHE.get();
        if (c.owner != continents) { // another world or seed: forget everything
            c.owner = continents;
            java.util.Arrays.fill(c.used, false);
        }
        long key = ((long) gx << 32) ^ (gz & 0xFFFFFFFFL);
        int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 51) & (CACHE - 1);
        if (c.used[slot] && c.keys[slot] == key) return c.vals[slot];
        int lx = gx * GRID, lz = gz * GRID;
        final int r = 40, d = 28; // 28 = 40 / sqrt 2
        float sum = continents.getValue(lx, lz) * 2.0f
                + continents.getValue(lx + r, lz) + continents.getValue(lx - r, lz) + continents.getValue(lx, lz + r) + continents.getValue(lx, lz - r)
                + continents.getValue(lx + d, lz + d) + continents.getValue(lx - d, lz + d) + continents.getValue(lx + d, lz - d) + continents.getValue(lx - d, lz - d);
        float v = sum / 10.0f;
        c.used[slot] = true;
        c.keys[slot] = key;
        c.vals[slot] = v;
        return v;
    }

    public static float effectiveCoast(NoiseGenerator n, float continentCoast, int wx, int wz) {
        NovigenColumnCache.Area area = NovigenColumnCache.area(n, wx, wz);
        if (area == null) return effectiveCoastOf(n, continentCoast, wx, wz);
        int at = NovigenColumnCache.at(wx, wz);
        long known = area.coast[at];
        if ((int) (known >>> 32) == Float.floatToRawIntBits(continentCoast)) return Float.intBitsToFloat((int) known);
        float coast = effectiveCoastOf(n, continentCoast, wx, wz);
        area.coast[at] = NovigenColumnCache.Area.coast(continentCoast, coast);
        return coast;
    }

    private static float effectiveCoastOf(NoiseGenerator n, float continentCoast, int wx, int wz) {
        if (NovigenConfig.archipelagoContinents) return archipelagoCoast(n, continentCoast + coastRagged(n, wx, wz), wx, wz);
        float coast = continentCoast + coastRagged(n, wx, wz);
        if (coast < -24.0f) {
            float island = islandField(n, wx, wz);
            if (island > 0.0f) {
                if (island * 0.3f > coast) coast = island * 0.3f; // the island's own land, in blocks like the sea around it
            } else if (island > -9000.0f) {
                // Open sea around an island. The raw field climbs several units per block (it is noise times 160), so using it as the distance, and
                // switching to it at -60, made the sea floor jump up to 30 blocks at a straight line around every island. As a distance in blocks it is
                // scaled down to a believable slope (the field itself sinks where the archipelago region fades out), and the coast is the nearer of the two
                // shores, so the floor rises from the continent's deep water to the island without any step.
                float dist = -island * 0.3f;
                if (-dist > coast) coast = -dist;
            }
        }
        if (coast < -24.0f - OPEN_ISLAND_CLEARANCE) {
            // Open-sea islands: the nearer shore wins, and an island loses ground continuously toward the continent (no cliff, no wall)
            float open = openIslandField(n, wx, wz);
            float room = -coast - OPEN_ISLAND_CLEARANCE;
            if (room < open) open = room;
            if (open > coast) coast = open;
        }
        return coast;
    }

    /** Blocks by which the open-sea islands keep further away from a mega archipelago than from a plain coast (fading out 500 to 1100 blocks off it). */
    static final float ARCHIPELAGO_CLEARANCE = 400.0f;

    /**
     * {@link #effectiveCoast} with mega archipelago continents ({@link NovigenArchipelago}): the continent (coast distance {@code ac}, ragged edge
     * included) becomes islands, and the open-sea islands stay out of the archipelago's reach. They shrink away toward it continuously instead of
     * being cut off at a line: each one may only rise as far as the room left beyond its gate, and blends in over the first 60 blocks of that room.
     */
    static float archipelagoCoast(NoiseGenerator n, float ac, int wx, int wz) {
        float coast = NovigenArchipelago.coast(n, ac, wx, wz, NovigenConfig.sparseArchipelagoShare);
        if (coast > NO_ISLAND_INLAND) return coast; // the biggest island cannot be nearer than this shore
        float near = ARCHIPELAGO_CLEARANCE * smooth(-1100.0f, -500.0f, ac);
        // The land is the union of the archipelago and the two island fields, so the signed distance is the largest of the three. An island field is
        // a distance too, but one that stays clear of what is already there: it is lowered by how deep the column lies inside the clearance zone of
        // that land (a few dozen blocks, and a lot more off an archipelago), so an island shrinks away toward the land and never touches it. Every
        // part changes by a few blocks per block at most and is flat (the cap) where no island is near, so the sum has no step anywhere: the sea
        // floor, which follows it, is as smooth as the distance. Past SEA_DISTANCE_CAP blocks from any land the distance is the cap, which is
        // deeper than the floor still deepens anyway.
        float clear1 = Math.max(0.0f, 24.0f + near + coast);
        float fx = islandWarpX(n, wx, wz), fz = islandWarpZ(n, wx, wz);
        float i1 = Math.max(clusterIslandDistance(n, fx, fz), -SEA_DISTANCE_CAP) - clear1;
        if (i1 > coast) coast = i1;
        float clear2 = Math.max(0.0f, 24.0f + OPEN_ISLAND_CLEARANCE + near + coast);
        float i2 = Math.max(openIslandField(n, fx, fz), -SEA_DISTANCE_CAP) - clear2;
        if (i2 > coast) coast = i2;
        return coast;
    }

    /**
     * An island (at most 460 blocks in radius, see {@link #clusterIslandDistance} and {@link #openIslandField}) is lowered by 24 blocks and by the coast distance itself, so it can only
     * matter where 460 - 24 - coast is more than the coast.
     */
    private static final float NO_ISLAND_INLAND = 240.0f;

    /** The farthest sea distance (blocks off land) that the archipelago coast keeps apart: the sea floor has reached its deepest by then. */
    static final float SEA_DISTANCE_CAP = 520.0f;

    /**
     * Signed distance in blocks from the shore of the nearest island of the archipelago regions (positive inland), negative far out and capped at
     * -{@link #SEA_DISTANCE_CAP}. Like {@link #islandField}, but every island is decided as a whole by how strong the region is at its own centre
     * (not column by column, which made the field step where the region mask ended and the distance to the nearest island jump with it): none
     * where the region is weak, and smaller toward the edge of a region. Round blobs from jittered cells of 1100 blocks, the 3x3 cells around the
     * nearest centre searched, so every island that matters is found exactly.
     */
    private static float clusterIslandDistance(NoiseGenerator n, float fx, float fz) {
        int ci = Math.round(fx / 1100.0f - 0.5f);
        int cj = Math.round(fz / 1100.0f - 0.5f);
        return NovigenColumnCache.clusterIslands(n, ci, cj, islands -> findClusterIslands(n, ci, cj, islands)).distance(fx, fz, -SEA_DISTANCE_CAP);
    }

    private static void findClusterIslands(NoiseGenerator n, int ci, int cj, NovigenColumnCache.Islands islands) {
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                int i = ci + di;
                int j = cj + dj;
                float u = n.noise2(i * 37.9f + 501.3f + 4000.0f, j * 43.7f - 311.9f) * 0.5f + 0.5f;
                if (u < 0.4f) continue;
                float jx = n.noise2(i * 61.7f + 11.3f + 4000.0f, j * 47.3f - 5.9f);
                float jz = n.noise2(i * 53.1f - 207.7f + 4000.0f, j * 71.9f + 93.1f);
                float cx = (i + 0.5f + jx * 0.3f) * 1100.0f;
                float cz = (j + 0.5f + jz * 0.3f) * 1100.0f;
                float cluster = smooth(0.34f, 0.72f, n.noise2(cx / 1500.0f + 411.0f, cz / 1500.0f - 173.0f) * 0.5f + 0.5f);
                if (cluster < 0.25f) continue;
                float variety = n.noise2(cx / 520.0f - 63.0f, cz / 520.0f + 207.0f) * 0.5f + 0.5f;
                float t = (u - 0.4f) / (1.0f - 0.4f);
                islands.add(cx, cz, (150.0f + 60.0f * variety + t * t * 230.0f) * (0.6f + 0.4f * smooth(0.25f, 0.70f, cluster)));
            }
        }
    }

    /**
     * 0..1: how much of the archipelago-island hills ({@link #computeHeight}) a land column gets, from its raw continent coast distance plus the
     * ragged edge ({@code rc}). Plain continents: all of them off the continent ({@code rc < -24}), none on it; no land straddles that line there.
     * Mega archipelago continents: the islands do straddle it, so the hills fade in from -24 to -144 instead of standing up as a step.
     * {@link NovigenIslandLife#isIslandColumn} follows the same weight.
     */
    static float islandHillWeight(float rc) {
        if (NovigenConfig.archipelagoContinents) return smooth(-24.0f, -144.0f, rc);
        return rc < -24.0f ? 1.0f : 0.0f;
    }

    /** Computes the terrain surface height of a column. */
    /** -1..1 regional noise choosing the coast type: high = wide sandy beach, low = stony or basalt shelf, between = plain shore. */
    public static float shoreNoise(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 640.0f + 211.0f, wz / 640.0f - 97.0f) * 0.8f + n.noise2(wx / 190.0f - 33.0f, wz / 190.0f + 58.0f) * 0.25f;
    }

    /** Width in blocks of the beach or shore strip at this coast: 48..80 on plain shores, 80..150 on wide beaches. */
    public static float beachWidth(NoiseGenerator n, int wx, int wz) {
        float u = n.noise2(wx / 120.0f - 55.0f, wz / 120.0f + 14.0f) * 0.5f + 0.5f;
        float wide = smooth(0.10f, 0.38f, shoreNoise(n, wx, wz));
        float stony = stonyShore(n, wx, wz) ? 1.0f : 0.0f;
        return lerp(lerp(48.0f + 32.0f * u, 80.0f + 70.0f * u, wide), 45.0f + 30.0f * u, stony);
    }

    /** True on stretches of coast that are a flat stony or basalt shelf rather than sand. */
    public static boolean stonyShore(NoiseGenerator n, int wx, int wz) {
        return shoreNoise(n, wx, wz) < -0.32f;
    }

    // ------------------------------------------------------------------ Sea cliffs and sand beaches (shared with biome_tree.cl, terrain_parts.cl, height.cl)

    /** -1..1 regional noise: high = hard-rock coast with sea cliffs and headlands, low = soft coast (sand beaches and long arcs). */
    public static float cliffNoise(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 980.0f + 503.0f, wz / 980.0f - 261.0f) * 0.8f + n.noise2(wx / 300.0f - 29.0f, wz / 300.0f + 77.0f) * 0.25f;
    }

    /**
     * 0..1: how much a stretch of coast is a sea cliff coast (about a third of the coasts). Never on the basalt shelves (they have their own
     * regional noise), the Rocky Ridges coast takes precedence over it where both would stand (the terrain multiplies by 1 - rocky).
     */
    public static float cliffStrength(NoiseGenerator n, int wx, int wz) {
        float notStony = smooth(-0.30f, -0.15f, shoreNoise(n, wx, wz));
        return smooth(0.10f, 0.34f, cliffNoise(n, wx, wz)) * notStony;
    }

    /** Height of the sea cliffs above the water in blocks (low bluffs of 5 to bold 27 block walls, changing along the coast). */
    public static float cliffHeight(NoiseGenerator n, int wx, int wz) {
        float u = n.noise2(wx / 340.0f + 17.0f, wz / 340.0f - 91.0f) * 0.5f + 0.5f;
        return 5.0f + 22.0f * u * u;
    }

    /** Blocks over which the tableland above the cliffs falls back into the ordinary land: 40 to 85. */
    public static float cliffWidth(NoiseGenerator n, int wx, int wz) {
        return 40.0f + 45.0f * (n.noise2(wx / 210.0f - 71.0f, wz / 210.0f + 5.0f) * 0.5f + 0.5f);
    }

    /**
     * The land of a sea cliff coast: the ground behind the cliffs is lifted into a coastal tableland (the lift dies away inland over
     * {@code 3.5 x width}) and ends in a rough wall 6 to 12 blocks wide that drops to the water. Returns the new height.
     */
    public static float cliffLand(NoiseGenerator n, int wx, int wz, float coastDist, float landHeight, int seaLevel, float strength) {
        float ch = cliffHeight(n, wx, wz);
        float cw = cliffWidth(n, wx, wz);
        float jit = n.noise2(wx / 11.0f + 7.0f, wz / 11.0f - 29.0f) * 2.6f + n.noise2(wx / 4.3f - 13.0f, wz / 4.3f + 41.0f) * 1.0f;
        float cc = coastDist + jit;
        float wallW = 6.0f + 6.0f * (n.noise2(wx / 90.0f + 43.0f, wz / 90.0f - 7.0f) * 0.5f + 0.5f);
        float lift = ch * 0.85f * (1.0f - smooth(cw * 0.8f, cw * 3.5f, coastDist));
        float raised = landHeight + lift
                + n.noise2(wx / 17.0f - 3.0f, wz / 17.0f + 19.0f) * 0.9f * smooth(0.0f, wallW, cc);
        float prof = (seaLevel + 0.4f) + (raised - (seaLevel + 0.4f)) * smoother(0.0f, wallW, cc);
        return landHeight + (prof - landHeight) * strength;
    }

    /**
     * Pillars of rock standing in the water off a cliff coast (sea stacks): height in blocks above the sea (0 where none). A blob noise field
     * picks them, they stand 8 to 70 blocks off the cliffs and are tallest in the middle of a blob.
     */
    public static float cliffStack(NoiseGenerator n, int wx, int wz, float seaDist, float strength) {
        if (strength <= 0.0f || seaDist < 8.0f || seaDist > 70.0f) return 0.0f;
        float b = n.noise2(wx / 23.0f + 131.0f, wz / 23.0f - 47.0f) + n.noise2(wx / 9.0f - 5.0f, wz / 9.0f + 77.0f) * 0.25f;
        float where = smooth(-0.15f, 0.25f, n.noise2(wx / 160.0f - 301.0f, wz / 160.0f + 17.0f));
        float core = smooth(0.55f, 0.85f, b) * where * strength * smooth(8.0f, 16.0f, seaDist) * (1.0f - smooth(48.0f, 70.0f, seaDist));
        if (core <= 0.0f) return 0.0f;
        return core * (4.0f + 0.55f * cliffHeight(n, wx, wz));
    }

    /**
     * A sand beach at a signed distance from the water (land side, {@code coastDist >= 0}): a beach face that rises 1.6 to 3.4 blocks above the sea
     * over 14 to 40 blocks (steeper where the sand is coarse), a berm, and behind it low dunes that are higher in some regions. Returns the height
     * above the sea level in blocks.
     */
    public static float beachProfile(NoiseGenerator n, int wx, int wz, float coastDist) {
        float berm = 1.6f + 1.8f * (n.noise2(wx / 260.0f + 91.0f, wz / 260.0f - 43.0f) * 0.5f + 0.5f);
        float slope = 0.07f + 0.07f * (n.noise2(wx / 330.0f - 17.0f, wz / 330.0f + 211.0f) * 0.5f + 0.5f);
        float bermDist = berm / slope;
        float face = berm * smoother(0.0f, bermDist, coastDist);
        float duneAmp = 0.8f + 2.7f * smooth(0.05f, 0.45f, n.noise2(wx / 400.0f + 23.0f, wz / 400.0f - 157.0f));
        float dunes = (n.noise2(wx / 17.0f + 5.0f, wz / 13.0f - 9.0f) * 0.5f + 0.5f) * duneAmp * smooth(bermDist, bermDist + 20.0f, coastDist);
        return 0.3f + face + dunes + n.noise2(wx / 5.0f + 9.0f, wz / 5.0f - 3.0f) * 0.35f;
    }

    /** On a stony shelf: true where it is basalt formations rather than gravel and stone. */
    public static boolean basaltShore(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 420.0f - 301.0f, wz / 420.0f + 163.0f) > 0.05f;
    }

    // ------------------------------------------------------------------ Rocky Ridges: a skerry coast of glacially smoothed granite
    // Everything here is a pure function of the terrain noise, the position and the climate temperature (cast to float, as the GPU kernel gets it),
    // so the chunks, the biome layer, SeedGen and gpu/terrain_parts.cl + gpu/height.cl agree. Keep the kernel in step with any change.

    /** How far out to sea (blocks) a rocky coast carries skerries and its rock shelf; the ordinary sea floor takes over beyond it. */
    public static final float SKERRY_REACH = 96.0f;
    /** The ice flow the whalebacks lie along: toward the south-east (bearing about 143 degrees, the NW-SE grain of the Turku archipelago). */
    private static final float FLOW_X = 0.602f;
    private static final float FLOW_Z = 0.799f;

    /**
     * 0..1: how much a stretch of coast is Rocky Ridges (the biome stands where this is above 0.5, the terrain blends in with it). Regional
     * noise picks about a third of the coasts, and only seas that are the plain or the cold ocean carry it (climate temperature about -0.40 to
     * 0.10): never frozen, lukewarm or warm seas.
     */
    public static float rockyRidgeStrength(NoiseGenerator n, int wx, int wz, double temp) {
        float t = (float) temp;
        float climate = smooth(-0.44f, -0.38f, t) * (1.0f - smooth(0.06f, 0.14f, t));
        if (climate <= 0.0f) return 0.0f;
        float region = n.noise2(wx / 760.0f + 911.0f, wz / 760.0f - 377.0f) * 0.8f
                + n.noise2(wx / 240.0f - 61.0f, wz / 240.0f + 143.0f) * 0.2f;
        return smooth(0.30f, 0.70f, smooth(0.0f, ROCKY_REGION_EDGE, region) * climate);
    }

    /** The regional noise reaches full Rocky Ridges at this value (half of it is the biome's edge). */
    static final float ROCKY_REGION_EDGE = 0.26f;

    /** How far inland (blocks) Rocky Ridges reach from the water: 48 to 100, changing along the coast. */
    public static float rockyRidgeWidth(NoiseGenerator n, int wx, int wz) {
        return 48.0f + 52.0f * (n.noise2(wx / 300.0f - 233.0f, wz / 300.0f + 71.0f) * 0.5f + 0.5f);
    }

    /** One knob field: twice as long along the ice flow ({@code a}) as across it ({@code b}). */
    private static float rockyKnob(NoiseGenerator n, float a, float b) {
        return n.noise2(a / 58.0f + 101.0f, b / 27.0f - 37.0f) * 0.75f + n.noise2(a / 22.0f - 11.0f, b / 12.0f + 59.0f) * 0.25f;
    }

    /**
     * A joint crack: a thin, winding crack in the rock, 1 to 2 blocks across and up to 3 deep. It runs where a smooth noise field crosses zero, so
     * it bends and branches like a real fracture (never a straight ruled line, never evenly spaced) and it is open only in segments. {@code u} and
     * {@code v} are the rock's own coordinates (the field is stretched by {@code su} and {@code sv}), {@code salt} tells the sets apart. Returns how
     * deep it cuts here.
     */
    private static float rockyCleft(NoiseGenerator n, float u, float v, float su, float sv, float salt) {
        float f = n.noise2(u / su + salt, v / sv - salt) * 0.85f + n.noise2(u / 13.0f - salt, v / 17.0f + salt) * 0.15f;
        float w = 0.03f + 0.025f * (n.noise2(u / 27.0f + salt * 0.5f, v / 31.0f - 9.0f) * 0.5f + 0.5f);
        float d = Math.abs(f);
        if (d >= w) return 0.0f;
        float open = smooth(-0.1f, 0.25f, n.noise2(u / 41.0f + salt * 0.3f, v / 37.0f + 33.0f));
        return (1.0f - d / w) * 3.0f * open;
    }

    /** The deepest crack of the two crack sets at the rock coordinates {@code a} (along the ice flow) and {@code b} (across it). */
    static float rockyCracks(NoiseGenerator n, float a, float b) {
        return Math.max(rockyCleft(n, a, b, 67.0f, 31.0f, 301.0f), rockyCleft(n, a * 0.64f + b * 0.77f, b * 0.64f - a * 0.77f, 44.0f, 58.0f, -517.0f));
    }

    /**
     * Blocks of bare rock relief on a rocky coast, 0 to about 10: whalebacks (roches moutonnées) twice as long as wide, all lying along one ice
     * flow that a broad warp bends by a few degrees from place to place. The knob field is read a second time upstream by its own height, which
     * steepens the down-ice (lee) side into short steps and stretches the up-ice (stoss) side into a long smooth ramp. Two sets of winding
     * cracks cut narrow clefts into it, where soil and pines collect.
     */
    public static float rockyRidgeRelief(NoiseGenerator n, int wx, int wz) {
        float px = wx + n.noise2(wx / 310.0f + 5.0f, wz / 310.0f - 9.0f) * 34.0f;
        float pz = wz + n.noise2(wx / 310.0f - 71.0f, wz / 310.0f + 3.0f) * 34.0f;
        float a = px * FLOW_X + pz * FLOW_Z;
        float b = pz * FLOW_X - px * FLOW_Z;
        float g1 = rockyKnob(n, a, b);
        float g = rockyKnob(n, a - 10.0f * g1, b);
        float dome = Math.max(0.0f, Math.min(1.0f, (g + 0.12f) / 0.95f));
        // half a smoothstep (flat at the foot, so the rock slides into the water at a gentle angle) and half a dome (round on top)
        float shape = dome * dome * (1.5f - dome) + dome * (1.0f - 0.5f * dome);
        float rel = shape * 9.5f
                + n.noise2(a / 9.0f + 7.0f, b / 6.0f - 3.0f) * 0.9f * Math.min(1.0f, dome * 4.0f);
        float cleft = rockyCracks(n, a, b);
        rel -= cleft * Math.min(1.0f, rel / 3.0f);
        return Math.max(0.0f, rel);
    }

    /**
     * The ground of a rocky coast at a signed coast distance (positive inland): a rock platform that rises slowly inland and sinks slowly out to
     * sea, with the whaleback relief on it. The two sides meet at the coastline (2.5 blocks under the water plus three quarters of the relief), so
     * the waterline wanders between the knobs (coves and sounds between them) and the knobs further out stand up as skerries, lower and fewer the
     * further out they are.
     */
    public static float rockyShore(NoiseGenerator n, int wx, int wz, float coastDist, int seaLevel) {
        float rel = rockyRidgeRelief(n, wx, wz);
        if (coastDist >= 0.0f) {
            float base = seaLevel - 2.5f + Math.min(coastDist, 120.0f) * 0.06f;
            return base + rel * (0.75f + 0.25f * smooth(0.0f, 60.0f, coastDist));
        }
        float d = -coastDist;
        float base = seaLevel - 2.5f - d * 0.035f;
        return base + rel * (0.75f - 0.30f * smooth(0.0f, SKERRY_REACH, d));
    }

    private static final int RELIEF_SIDE = 256; // per thread, direct mapped by the low bits: any 256 x 256 area fits without collisions

    /** Per thread: the climate-independent parts of the mountain relief at positions already asked for. */
    private static final class ReliefCache {
        NoiseGenerator noise;
        ContinentalNoise continents;
        boolean tectonic, archipelago;
        float sparseShare;
        int style, offsetX, offsetZ;
        final long[] keys = new long[RELIEF_SIDE * RELIEF_SIDE];
        final boolean[] used = new boolean[RELIEF_SIDE * RELIEF_SIDE];
        final float[] strength = new float[RELIEF_SIDE * RELIEF_SIDE];
        final float[] parts = new float[RELIEF_SIDE * RELIEF_SIDE * NovigenMountains.PARTS];

        /** The slot of a position, filled; {@code strength[slot] <= 0} means no relief there. */
        int slot(int x, int z) {
            long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
            int slot = (x & (RELIEF_SIDE - 1)) * RELIEF_SIDE + (z & (RELIEF_SIDE - 1));
            if (this.used[slot] && this.keys[slot] == key) return slot;
            this.used[slot] = false;
            float m = mountainMask(this.noise, x, z);
            if (m > 0.0f && this.continents != null) {
                m *= coastFade(this.noise, x, z, effectiveCoast(this.noise, continentValue(this.continents, x + this.offsetX, z + this.offsetZ), x, z));
            }
            if (m > 0.0f) NovigenMountains.prepare(this.noise, x, z, m, this.parts, slot * NovigenMountains.PARTS);
            this.strength[slot] = m;
            this.keys[slot] = key;
            this.used[slot] = true;
            return slot;
        }
    }

    private static final ThreadLocal<ReliefCache> RELIEF_CACHE = ThreadLocal.withInitial(ReliefCache::new);

    /** This thread's relief cache, emptied when the world or a setting the relief depends on is another one than before. */
    private static ReliefCache reliefCache(NoiseGenerator noise, ContinentalNoise continents) {
        ReliefCache c = RELIEF_CACHE.get();
        if (c.noise != noise || c.continents != continents || c.tectonic != NovigenConfig.tectonicTerrain || c.style != NovigenTectonics.style
                || c.offsetX != NovigenConfig.landmassOffsetX || c.offsetZ != NovigenConfig.landmassOffsetZ
                || c.archipelago != NovigenConfig.archipelagoContinents || c.sparseShare != NovigenConfig.sparseArchipelagoShare) {
            c.noise = noise;
            c.continents = continents;
            c.tectonic = NovigenConfig.tectonicTerrain;
            c.style = NovigenTectonics.style;
            c.offsetX = NovigenConfig.landmassOffsetX;
            c.offsetZ = NovigenConfig.landmassOffsetZ;
            c.archipelago = NovigenConfig.archipelagoContinents;
            c.sparseShare = NovigenConfig.sparseArchipelagoShare;
            java.util.Arrays.fill(c.used, false);
        }
        return c;
    }

    /** Mountain relief at one column, including the range mask and the coast fade (0 outside the ranges). */
    private static float mountainReliefAt(ReliefCache cache, int x, int z, float flat, double temp, double rain) {
        int slot = cache.slot(x, z);
        return cache.strength[slot] > 0.0f ? NovigenMountains.finish(cache.parts, slot * NovigenMountains.PARTS, flat, temp, rain) : 0.0f;
    }

    /** Ring radii of the slope limiter and the rise (blocks per block of radius) a column may stand above the ring's average. */
    private static final int[] RING_R = {6, 16, 40};
    private static final float[] RING_S = {0.45f, 0.40f, 0.35f};
    private static final int RING_N = 12;
    /** Width (blocks) over which the limiter's ceiling blends in, so it never leaves a crease. */
    private static final float SMIN_K = 8.0f;

    /** The ring radii and sample count of the slope limiter, for the GPU kernel header (which must use the very same tables). */
    static int[] RING_R_VALUES() {
        return RING_R.clone();
    }

    static int RING_N_VALUE() {
        return RING_N;
    }

    /** Polynomial smooth minimum: min(a, b), rounded over a band of width k where the two are close. */
    static float smin(float a, float b, float k) {
        float h = Math.max(k - Math.abs(a - b), 0.0f) / k;
        return Math.min(a, b) - h * h * k * 0.25f;
    }

    /**
     * Mountain relief with cliffs and lone pillars cut down: a column may stand at most a set height above the average relief of a ring of
     * twelve samples around it (6, 16 and 40 blocks out), and the ceiling blends in smoothly. The average is a blur of the relief, so the
     * ceiling is a smooth surface and the result has no copies of the terrain in it. (The earlier limiter took the minimum over single
     * probes, "neighbour plus slope times distance": every probe is the relief shifted by its offset, so the flanks became shifted copies of
     * the foothill outline stacked up the slope, the staircase and sawtooth ridges, and whole massifs sank by up to 40 blocks.) Broad even
     * slopes are left alone (a straight ramp equals its ring average). Pure function of the noise and the position, so the chunk generator and
     * SeedGen LODs agree.
     */
    static float limitedMountainElevation(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, float mountains,
            float flat, double temp, double rain) {
        ReliefCache cache = reliefCache(noise, continents);
        int own = cache.slot(wx, wz);
        // a caller may pass a strength of its own (tests, tools); the cache only answers for the position's real one
        float e = mountains > 0.0f && cache.strength[own] == mountains
                ? NovigenMountains.finish(cache.parts, own * NovigenMountains.PARTS, flat, temp, rain)
                : NovigenMountains.mountainElevation(noise, wx, wz, mountains, flat, temp, rain);
        // the Emerald Mountains keep their knife-edge crests: their columns may stand much higher above the rings
        float sharp = 1.0f + NovigenMountains.EMERALD_CREST_ALLOWANCE * NovigenMountains.emeraldWeight(noise, wx, wz, temp)
                + NovigenMountains.RUBY_CREST_ALLOWANCE * NovigenMountains.rubyWeight(noise, wx, wz, temp);
        float ceil = Float.MAX_VALUE;
        for (int k = 0; k < RING_R.length; k++) {
            int r = RING_R[k];
            float allow = RING_S[k] * r * sharp;
            if (e + SMIN_K <= allow) continue; // the ring average is never below 0, so this ring cannot reach the column
            float sum = 0.0f;
            for (int j = 0; j < RING_N; j++) {
                double ang = (j + 0.5 * k) * (2.0 * Math.PI / RING_N); // each ring turned half a step against the last
                sum += mountainReliefAt(cache, wx + (int) Math.round(Math.cos(ang) * r), wz + (int) Math.round(Math.sin(ang) * r), flat, temp, rain);
            }
            float c = sum / RING_N + allow;
            ceil = ceil == Float.MAX_VALUE ? c : smin(ceil, c, SMIN_K);
        }
        return ceil == Float.MAX_VALUE ? e : Math.max(0.0f, smin(e, ceil, SMIN_K));
    }

    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel) {
        return computeHeight(noise, continents, wx, wz, seaLevel, 0.0f);
    }

    /**
     * @param flat 0..1 flatness requested by the biome layer (smoothly interpolated, so there are no seams):
     *             flat biomes such as Terralith's shrublands and valleys damp the hills and the swell
     */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat) {
        double approxTemp = noise.noise2(wx / 900.0f, wz / 900.0f);
        double approxRain = noise.noise2((wx + 12345.0f) / 800.0f, (wz - 54321.0f) / 800.0f);
        return computeHeight(noise, continents, wx, wz, seaLevel, flat, approxTemp, approxRain);
    }

    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, double temp, double rain) {
        return computeHeight(noise, continents, wx, wz, seaLevel, flat, 0.0f, 0.0f, temp, rain);
    }

    /**
     * @param lowland 0..1 requested by the biome layer for swamps, marshes and floodplains: the ground sits just above the water table
     *                (a metre or two over sea level) instead of riding the broad swell, so wetlands are low, not on a hill
     */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, double temp, double rain) {
        return computeHeight(noise, continents, wx, wz, seaLevel, flat, lowland, 0.0f, temp, rain);
    }

    /**
     * @param flooded 0..1 requested by the biome layer for mangrove swamps: the ground lies under shallow water (one to three blocks) with mud banks and
     *                islets just above it, so the trees stand in the water and the biome is not a dry forest
     */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, double temp, double rain) {
        return Math.round(computeHeightF(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, 0.0f, temp, rain));
    }

    /** As above with {@code dunes}: 0..1 requested by the biome layer for deserts (see {@link #duneHeight}). */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, float terraced, float dunes, double temp, double rain) {
        return Math.round(computeHeightF(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, terraced, dunes, temp, rain));
    }

    /** As above with {@code terraced}: 0..1 requested by the biome layer for Sand Swept Savanna (see {@link #sandTerraceHeight}). */
    public static int computeHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, float terraced, double temp, double rain) {
        return Math.round(computeHeightF(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, terraced, temp, rain));
    }

    /**
     * Sand Swept Savanna ground: the land is pulled onto broad flat sandy shelves, 3 to 4.5 blocks apart, joined by short risers, the way wind and
     * water cut a dry country into steps. The edges of the shelves wander (a warp of about 1.6 blocks of height at 70 and 23 block scales), so the
     * risers wind and are no contour lines. Nothing happens within a few blocks of the water, where the coast blend takes over.
     * Mirrored line for line in height.cl.
     */
    static float sandTerraceHeight(NoiseGenerator noise, int wx, int wz, int seaLevel, float landHeight, float terraced) {
        float rel = landHeight - seaLevel;
        float stepH = 3.0f + 1.5f * (noise.noise2(wx / 310.0f + 211.0f, wz / 310.0f - 77.0f) * 0.5f + 0.5f);
        float warp = noise.noise2(wx / 70.0f + 9.0f, wz / 70.0f - 31.0f) * 1.6f + noise.noise2(wx / 23.0f - 4.0f, wz / 23.0f + 17.0f) * 0.5f;
        float q = (rel + warp) / stepH;
        float fl = (float) Math.floor(q);
        float shelf = (fl + smooth(0.70f, 0.94f, q - fl)) * stepH - warp;
        float k = terraced * smooth(2.0f, 7.0f, rel);
        return lerp(landHeight, seaLevel + shelf, 0.9f * k);
    }

    /**
     * The ground height of a column before it is rounded to a whole block. {@link #computeHeight} is exactly {@code Math.round} of this, so
     * the fraction says where inside its block the real surface lies: the smooth snow and sand layers use it to follow the ground instead of
     * the staircase of whole blocks.
     */
    public static float computeHeightF(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, double temp, double rain) {
        return computeHeightF(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, 0.0f, temp, rain);
    }

    public static float computeHeightF(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, float terraced, double temp, double rain) {
        return computeHeightF(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, terraced, 0.0f, temp, rain);
    }

    /**
     * Smooth dune country (deserts): long, wind-stretched, domain-warped dune bodies of up to about 19 blocks, with soft crest lines. One pure
     * function of position and the seed noise, so it is also in the GPU kernel (height.cl), line for line. {@code dunes} is 0..1 from the biome layer.
     */
    static float duneHeight(NoiseGenerator noise, int wx, int wz, int seaLevel, float landHeight, float dunes) {
        float rel = landHeight - seaLevel;
        float k = dunes * smooth(2.0f, 6.0f, rel);
        float x = wx + noise.noise2(wx / 210.0f + 3.0f, wz / 210.0f - 8.0f) * 70.0f;
        float z = wz + noise.noise2(wx / 210.0f - 41.0f, wz / 210.0f + 17.0f) * 70.0f;
        float big = noise.noise2(x / 300.0f + 7.0f, z / 140.0f - 13.0f);
        float mid = noise.noise2(x / 120.0f - 29.0f, z / 60.0f + 5.0f);
        float body = smooth(-0.45f, 0.5f, big * 0.8f + mid * 0.2f);
        float crest = 1.0f - Math.abs(noise.noise2(x / 95.0f + 11.0f, z / 48.0f - 3.0f));
        float h = seaLevel + 5.0f + body * 14.0f + crest * crest * 3.0f * body;
        return lerp(landHeight, h, 0.95f * k);
    }

    public static float computeHeightF(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int seaLevel,
            float flat, float lowland, float flooded, float terraced, float dunes, double temp, double rain) {
        // Warp the sampling position so ridges and hills do not line up along straight axes
        float fx = warpX(noise, wx, wz, 0.0011f, 120.0f);
        float fz = warpZ(noise, wx, wz, 0.0011f, 120.0f);

        // Roughness mask: 0 = open plains, 1 = broken hill country
        float roughness = smooth(-0.35f, 0.45f, noise.noise2(wx / 900.0f + 17.0f, wz / 900.0f - 91.0f)) * (1.0f - flat);

        // Rolling hills (fBm over three scales)
        float hills = noise.noise2(fx / 250.0f, fz / 250.0f) * 12.0f
                + noise.noise2(fx / 88.0f, fz / 88.0f) * 5.5f
                + noise.noise2(fx / 30.0f, fz / 30.0f) * 2.2f
                + noise.noise2(fx / 14.0f, fz / 14.0f) * 0.25f;
        float baseline = (noise.noise2(wx / 1500.0f, wz / 1500.0f) + 1.0f) * 0.5f * 14.0f; // 0..14 broad swell
        float landHeight = seaLevel + 4.0f + baseline * lerp(1.0f, 0.35f, flat)
                + hills * lerp(0.45f, 1.45f, roughness) * lerp(1.0f, 0.4f, flat);

        // Fine terracing of open land: gentle two-block steps, strongest on flat ground
        float flatness = 1.0f - smooth(0.2f, 0.9f, roughness);
        float terr = (landHeight - seaLevel) / 2.0f;
        float tFrac = terr - (float) Math.floor(terr);
        float stepped = ((float) Math.floor(terr) + smooth(0.25f, 0.75f, tFrac)) * 2.0f + seaLevel;
        landHeight = lerp(landHeight, stepped, (NovigenConfig.tectonicTerrain ? 0.0f : 0.45f) * flatness * (1.0f - lowland) * (1.0f - smooth(0.1f, 0.4f, mountainMask(noise, wx, wz))));

        // Many small ponds in low open ground
        float pondNoise = noise.noise2(wx / 52.0f + 411.0f, wz / 52.0f - 173.0f)
                + noise.noise2(wx / 19.0f - 53.0f, wz / 19.0f + 29.0f) * 0.12f;
        float pond = smooth(0.50f, 0.68f, pondNoise) * (1.0f - smooth(seaLevel + 3.0f, seaLevel + 6.0f, landHeight)); // only on ground about at the water table: higher up a half-strength pull made dry pits
        if (pond > 0.0f) {
            float basin = seaLevel - 2.0f - pond * 1.5f;
            landHeight = lerp(landHeight, Math.min(landHeight, basin), pond);
        }

        // Wetland biomes lie low: pulled to just above the water table, with a little noise so it is not a billiard table
        if (lowland > 0.0f) {
            // nearly level: a wide plateau with at most a rare half-block drift, so wetlands do not turn into grass terraces with dirt risers
            float table = seaLevel + 1.5f + noise.noise2(wx / 90.0f - 3.0f, wz / 90.0f + 12.0f) * 0.45f;
            landHeight = lerp(landHeight, Math.min(landHeight, table), lowland * 0.9f);
        }

        // Mangrove swamp: a mosaic of shallow pools (water one to three blocks deep) and mud banks a block or so above the water, with the
        // channels between them winding. The shore blend and the river code below leave it flooded.
        float floodedFloor = 0.0f;
        if (flooded > 0.0f) {
            float bankMask = smooth(0.46f, 0.62f, noise.noise2(wx / 30.0f + 311.0f, wz / 30.0f - 129.0f) * 0.5f + 0.5f
                    + noise.noise2(wx / 11.0f - 7.0f, wz / 11.0f + 23.0f) * 0.07f);
            float bed = seaLevel - 2.2f + noise.noise2(wx / 70.0f + 5.0f, wz / 70.0f - 31.0f) * 0.9f + noise.noise2(wx / 9.0f, wz / 9.0f) * 0.3f;
            float bankTop = seaLevel + 0.5f + (noise.noise2(wx / 16.0f - 3.0f, wz / 16.0f + 9.0f) * 0.5f + 0.5f) * 1.1f;
            floodedFloor = lerp(bed, bankTop, bankMask);
            landHeight = lerp(landHeight, floodedFloor, flooded);
        }

        // Sand Swept Savanna: broad sandy shelves with short winding risers (after the flooded floor, before the ranges, rivers and the coast)
        if (terraced > 0.0f) {
            landHeight = sandTerraceHeight(noise, wx, wz, seaLevel, landHeight, terraced);
        }

        // Deserts: smooth dune bodies replace the rolling land (before the ranges, rivers and the coast, like the terracing above)
        if (dunes > 0.0f) {
            landHeight = duneHeight(noise, wx, wz, seaLevel, landHeight, dunes);
        }

        // Mountain ranges: multi-archetype procedural massif system (NovigenMountains)
        // Standing rule: terrain builds up gradually from the sea. Mountain strength fades in with the distance from the coast
        // (nothing within ~60 blocks, full strength from ~800), so beaches give way to plains and foothills before the peaks.
        float coastEff = Float.MAX_VALUE;
        if (continents != null) {
            coastEff = effectiveCoast(noise, continentValue(continents, wx + NovigenConfig.landmassOffsetX, wz + NovigenConfig.landmassOffsetZ), wx, wz);
        }
        float mountains = mountainMask(noise, wx, wz) * coastFade(noise, wx, wz, coastEff);
        // Hill country (Minecraft 1.18+ style rolling land with ridge and valley lines): between the plains and the big ranges, away from the
        // coast, damped by the biome layer's flatness and wetlands, and left to the ranges where they rise. Added after the terracing and the
        // wetland pull so it is smooth, and before the ranges, valleys and rivers, which cut and carve through it.
        if (NovigenConfig.tectonicTerrain) {
            float hill = NovigenTectonics.hillRelief(noise, wx, wz);
            if (hill > 0.0f) {
                float damp = (1.0f - flat) * (1.0f - lowland) * smooth(40.0f, 420.0f, coastEff) * (1.0f - 0.85f * smooth(0.10f, 0.45f, mountains));
                landHeight += hill * damp;
            }
        }
        if (mountains > 0.0f) {
            landHeight += limitedMountainElevation(noise, continents, wx, wz, mountains, flat, temp, rain);
        }

        // Terraced rocky hillsides and cliff ledges (Conquest-style): on mountain flanks the height is pulled toward
        // 5..8 block shelves, so slopes read as stepped rock walls with grassy ledges instead of one smooth ramp.
        if (mountains > 0.05f) {
            float rel = landHeight - seaLevel;
            float stepH = 5.0f + 3.0f * (noise.noise2(wx / 260.0f + 61.0f, wz / 260.0f - 17.0f) * 0.5f + 0.5f);
            float q = rel / stepH;
            float fl = (float) Math.floor(q);
            float shelf = (fl + smooth(0.55f, 0.95f, q - fl)) * stepH;
            float mid = smooth(14.0f, 30.0f, rel) * (1.0f - smooth(50.0f, 85.0f, rel));
            landHeight = lerp(landHeight, seaLevel + shelf, (NovigenConfig.tectonicTerrain ? 0.0f : 0.28f) * mid * smooth(0.05f, 0.45f, mountains));
        }

        // Canyon regions replace the rolling land, blended at their edges
        float canyon = canyonMask(noise, wx, wz, temp);
        if (canyon > 0.0f) {
            landHeight = lerp(landHeight, canyonHeight(noise, wx, wz, seaLevel), canyon);
        }

        // Rivers, GT:NH style: open valleys on lowlands, transitioning underground into vaulted tunnels when a river meets a tall mountain
        float riverD = riverBlockDistance(noise, wx, wz);
        float channelWidth = riverHalfWidth(noise, wx, wz);
        float valley = 1.0f - smooth(channelWidth * 1.15f, channelWidth * 1.15f + 64.0f, riverD);
        // Vanilla-like bed: one smooth channel, about 2.5 blocks deep in the middle and shoaling to the water line at the edges
        float rr = Math.min(1.0f, riverD / Math.max(1.0f, channelWidth));
        float riverBed = seaLevel - 0.4f - (riverMaxDepth(noise, wx, wz) - 0.4f) * (1.0f - (float) Math.pow(rr, 1.7));
        float bank = riverD < channelWidth + 300.0f ? 1.0f : 0.0f;

        float mountainTunnel = smooth(0.16f, 0.38f, mountains);
        float surfaceAllowed = 1.0f - mountainTunnel;

        float valleyFloor = glacialValleyFloor(noise, wx, wz, landHeight, riverD, channelWidth, seaLevel);
        landHeight = lerp(landHeight, valleyFloor, surfaceAllowed);

        if (continents != null) {
            // Ragged coast (dents, bays, points) plus archipelagos of islands scattered over the open ocean
            float coastDist = coastEff;
            // Rocky Ridges coasts: granite whalebacks instead of a beach on land, skerries and a rock shelf out to sea (blended by the strength)
            float rocky = rockyRidgeStrength(noise, wx, wz, temp);
            if (coastDist < 0.0f) {
                float d = -coastDist;
                // shallow shelf, then a drop-off to the deep (no wall at the water's edge)
                float shallow = seaLevel - 0.6f - Math.min(3.0f, d * 0.12f);
                float deep = seaLevel - 4.0f - Math.min(56.0f, d * 0.2f); // twice as deep as before (30 -> 60 below sea level), reached over a long, gentle slope
                // One smooth curve from the shore to the deep: a gentle shelf, a long even slope and a soft landing on the deep floor (a quintic ease
                // over 460 blocks, steepest 0.2 blocks per block, with no corner anywhere). The distance is warped by two slow waves (so the lines of
                // equal depth wind and are no copy of the coast) that are too gentle to fold it back, so depth only ever increases away from the shore.
                float ragged = noise.noise2(wx / 260.0f + 303.0f, wz / 260.0f - 211.0f) * 40.0f
                        + noise.noise2(wx / 95.0f - 71.0f, wz / 95.0f + 19.0f) * 8.0f;
                float dn = Math.max(0.0f, d + ragged);
                // the small bumps of the floor die away with the depth, so the deep is calm
                float calm = 1.0f - 0.7f * smooth(150.0f, 400.0f, d);
                float undulation = (noise.noise2(wx / 37.0f + 17.0f, wz / 37.0f - 9.0f) * 0.9f + noise.noise2(wx / 400.0f - 57.0f, wz / 400.0f + 83.0f) * 2.2f)
                        * smooth(12.0f, 80.0f, d) * calm;
                float floor = lerp(shallow, deep, smoother(20.0f, 480.0f, dn)) + undulation
                        + noise.noise2(wx / 150.0f, wz / 150.0f) * 1.5f
                        + noise.noise2(wx / 9.0f + 5.0f, wz / 9.0f - 2.0f) * 0.6f * (1.0f - smooth(60.0f, 160.0f, d));
                float cliff = cliffStrength(noise, wx, wz) * (1.0f - rocky);
                // Soft coasts: long sand bars parallel to the beach 28 to 52 blocks out, cut by gaps (rip channels) so they are no wall
                float barZone = smooth(18.0f, 34.0f, d) * (1.0f - smooth(40.0f, 64.0f, d));
                float barGap = smooth(-0.2f, 0.3f, noise.noise2(wx / 70.0f + 41.0f, wz / 70.0f - 13.0f));
                floor += 1.4f * barZone * barGap * (1.0f - cliff);
                if (cliff > 0.0f) {
                    // Bold coasts: the sea floor falls away 2.6 times faster than on a soft coast, after a small wave-cut platform at the cliff foot
                    float dd = d * 2.6f;
                    float dnS = Math.max(0.0f, dd + ragged);
                    float shallowS = seaLevel - 0.6f - Math.min(3.0f, dd * 0.12f);
                    float deepS = seaLevel - 4.0f - Math.min(56.0f, dd * 0.2f);
                    float steep = floor + (lerp(shallowS, deepS, smoother(20.0f, 480.0f, dnS)) - lerp(shallow, deep, smoother(20.0f, 480.0f, dn)));
                    float plat = seaLevel - 1.3f - 0.06f * d + noise.noise2(wx / 6.0f + 23.0f, wz / 6.0f - 3.0f) * 0.4f;
                    float platW = 1.0f - smooth(8.0f, 22.0f, d);
                    floor = floor + (lerp(steep, Math.max(steep, plat), platW) - floor) * cliff;
                    float stack = cliffStack(noise, wx, wz, d, cliff);
                    if (stack > 0.0f) floor = Math.max(floor, seaLevel - 1.5f + stack);
                }
                if (rocky > 0.0f && d < SKERRY_REACH) {
                    // the skerry belt fades into the ordinary sea floor over its last 50 blocks
                    floor = lerp(floor, rockyShore(noise, wx, wz, coastDist, seaLevel), rocky * (1.0f - smooth(60.0f, SKERRY_REACH, d)));
                }
                return floor;
            }
            // Coast types by noise (shared with the biome source and SeedGen): wide spread-out sandy beaches in some stretches,
            // plain narrow shores elsewhere, and stony or basalt shelves that sit flat and a little above the water
            float beachWidth = beachWidth(noise, wx, wz);
            if (coastDist < beachWidth) {
                float t = coastDist / beachWidth;
                t = t * t * (3.0f - 2.0f * t);
                float shoreHeight;
                if (stonyShore(noise, wx, wz)) {
                    float shelf = 2.4f + 2.2f * (noise.noise2(wx / 60.0f + 5.0f, wz / 60.0f - 77.0f) * 0.5f + 0.5f);
                    shoreHeight = seaLevel + shelf + noise.noise2(wx / 9.0f, wz / 9.0f) * 0.5f; // flat plateau with a few steps
                    t = smooth(0.35f, 1.0f, coastDist / beachWidth); // the shelf holds its height before it climbs into the land
                } else {
                    shoreHeight = seaLevel + beachProfile(noise, wx, wz, coastDist);
                    t = smooth(0.35f, 1.0f, coastDist / beachWidth); // the beach face, berm and dunes hold before the land takes over
                }
                float inland = lerp(Math.max(landHeight, shoreHeight), landHeight, flooded);
                landHeight = shoreHeight * (1.0f - t) + inland * t;
            }
            float cliffS = cliffStrength(noise, wx, wz) * (1.0f - rocky);
            if (cliffS > 0.0f && coastDist < cliffWidth(noise, wx, wz) * 3.5f) {
                landHeight = cliffLand(noise, wx, wz, coastDist, landHeight, seaLevel, cliffS);
            }
            if (rocky > 0.0f) {
                // Rocky Ridges: the whalebacks hold their own height over the first half of the band, then hand over to the land behind (the
                // beach version of it, so the inner edge meets the ordinary coast terrain without a step)
                float width = rockyRidgeWidth(noise, wx, wz);
                if (coastDist < width) {
                    float shore = rockyShore(noise, wx, wz, coastDist, seaLevel);
                    float t = smooth(0.45f, 1.0f, coastDist / width);
                    landHeight = lerp(landHeight, lerp(shore, landHeight, t), rocky);
                }
            }

            // Archipelago islands (land that is not part of a continent) get hills of their own: gentle rolling ones everywhere inland, rising
            // from the beach (nothing within 30 blocks of the water), and some taller ones on the big islands, whose inland distance gets large.
            float islandHills = coastDist > 0.0f
                    ? islandHillWeight(continents.getValue(wx + NovigenConfig.landmassOffsetX, wz + NovigenConfig.landmassOffsetZ) + coastRagged(noise, wx, wz))
                    : 0.0f;
            if (islandHills > 0.0f) {
                float ramp = smooth(4.0f, 50.0f, coastDist);
                float rolling = (noise.noise2(fx / 75.0f + 21.0f, fz / 75.0f - 9.0f) * 0.5f + 0.5f) * 9.0f
                        + noise.noise2(wx / 28.0f - 5.0f, wz / 28.0f + 13.0f) * 2.5f;
                float big = smooth(110.0f, 320.0f, coastDist);
                float tall = (noise.noise2(fx / 120.0f - 77.0f, fz / 120.0f + 31.0f) * 0.5f + 0.5f) * 16.0f;
                landHeight += islandHills * (ramp * Math.max(0.0f, rolling) + ramp * big * tall);
            }

            float riverH = applyRiver(landHeight, valley, bank, riverBed, seaLevel, riverD, channelWidth);
            landHeight = lerp(landHeight, riverH, surfaceAllowed);
        } else {
            float riverH = applyRiver(landHeight, valley, bank, riverBed, seaLevel, riverD, channelWidth);
            landHeight = lerp(landHeight, riverH, surfaceAllowed);
        }

        if (NovigenConfig.tectonicTerrain) {
            // A smooth slope rounded to whole blocks makes long parallel straight rows of steps. A little fine noise (about one block, a few
            // blocks across) breaks them into the uneven stair of natural ground; the water line and the shore are left alone, and the big ranges keep
            // most of their clean layered rock (the jitter is 60% weaker on them, and its fine part, the 7 and 3 block waves that cut a steep flank
            // into chunky saw teeth, is 80% weaker still: only the broad 16 block waviness is left there).
            float w = smooth(seaLevel + 2.0f, seaLevel + 6.0f, landHeight);
            if (w > 0.0f) {
                float fine = 0.12f * (1.0f - 0.8f * smooth(0.10f, 0.50f, mountains)); // fine 7/3 block waves nearly off: they made lone 1-block bumps on plains
                float jit = noise.noise2(wx / 16.0f + 5.0f, wz / 16.0f - 41.0f) * 0.30f
                        + (noise.noise2(wx / 7.0f + 211.0f, wz / 7.0f - 83.0f) * 0.60f
                        + noise.noise2(wx / 3.1f - 17.0f, wz / 3.1f + 59.0f) * 0.35f) * fine;
                landHeight += w * jit * (1.0f - 0.6f * smooth(0.10f, 0.50f, mountains)) * (1.0f - 0.85f * terraced); // the Sand Swept shelves stay flat
            }
        }
        return landHeight;
    }


    /**
     * Broad, flat glacial valley floor along rivers (Conquest-style): the land beside a river is planed down to a
     * floodplain 40..150 blocks wide, with wetland pools and reed-friendly shallows, and rises in steep walls to the
     * surrounding hills. Never raises ground, so it only ever cuts.
     */
    static float glacialValleyFloor(NoiseGenerator n, int wx, int wz, float landHeight, float riverD,
            float channelWidth, int seaLevel) {
        float floorW = 36.0f + 110.0f * smooth(-0.2f, 0.6f, n.noise2(wx / 700.0f + 3.0f, wz / 700.0f - 29.0f));
        float edge = channelWidth + floorW;
        if (riverD >= edge + 300.0f) {
            return landHeight;
        }
        float floor = seaLevel + 1.6f + n.noise2(wx / 40.0f + 7.0f, wz / 40.0f - 3.0f) * 0.7f
                + (riverD / edge) * 2.2f;
        // wetland pools and oxbow-like backwater scoops on the floodplain
        float wet = smooth(0.35f, 0.62f, n.noise2(wx / 36.0f - 91.0f, wz / 36.0f + 57.0f) * 0.5f + 0.5f)
                * (1.0f - smooth(0.55f * edge, 0.95f * edge, riverD));
        // (no fade-in at the channel edge: a fade left a thin dry strip between the river and its wetland pools, which showed up as a ridge standing in the water)
        floor = lerp(floor, seaLevel - 1.4f, wet);
        // steep wall: 0 on the floor, 1 on the surrounding land, over ~70 blocks (steeper where the land is high)
        float wall = Math.max(70.0f, Math.min(290.0f, (landHeight - floor) * 2.4f)); // long enough that mountain valleys are slopes, not cliffs
        float t = smooth(edge, edge + wall, riverD);
        float cut = lerp(floor, landHeight, t);
        return Math.min(landHeight, cut);
    }

    static float applyRiver(float landHeight, float valley, float bank, float riverBed, int seaLevel, float riverD, float channelWidth) {
        // Valley: ease the land toward the floodplain without abrupt cliffs (half strength: the slope below does the rest)
        if (bank <= 0.0f) {
            return landHeight;
        }
        float shore = seaLevel; // flush with the water line: banks are never raised above it
        if (riverD < channelWidth) {
            return riverBed;
        }
        // the bank slopes into the land: the higher the land, the longer the slope (never a vertical cut), smooth at both ends
        // Land that is already at or below the water line is left alone (no strip of bank is raised between a river and a pool)
        if (landHeight <= shore) {
            return landHeight;
        }
        float reach = Math.max(5.0f, Math.min(270.0f, (landHeight - shore) * 2.4f)); // never steeper than ~40 degrees, even in the mountains
        float u = Math.max(0.0f, Math.min(1.0f, (riverD - channelWidth) / reach));
        u = u * u * u * (u * (u * 6.0f - 15.0f) + 10.0f);
        return lerp(shore, landHeight, u);
    }
}
