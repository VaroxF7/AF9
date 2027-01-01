package com.ashfall.terrain.worldgen;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.TerraIceCaveBlocks;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.TerraColumns.Column;

/**
 * The surface of the Arctic's land ({@link TerraArctic}): the ice cap and its glaciers with firn on top, bare blue ice below the snow line and ice cliffs
 * where they end; dark rock walls and scree on everything steep; and on the ice-free coasts a tundra of coarse dirt, moss and sparse grass over permafrost,
 * with shingle at the water and old snow in the hollows. The rules (which ground lies where by ice thickness, height and slope) follow the surface of
 * "The Arctic" in Sprez's Realistic Terrain Generator, LGPL-3.0-only, see docs/ashfall_terrain-arctic-credits.md; the code is a new one for blocks and columns.
 *
 * <p>Pure functions of the biome source and the position, called from {@link TerraColumns#paintSurface}, so real chunks and SeedGen agree. Rock is left
 * as plain stone here: {@link TerraRockLayers} turns it into the Arctic's dark rocks after the ores are in place.
 */
final class TerraArcticGround {

    private TerraArcticGround() {}

    private static final BlockState PACKED = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState BLUE = Blocks.BLUE_ICE.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState MOSS = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    /** Height over the sea under which the wind and the thaw lay the ice of a glacier bare in places; above it all is snow but for a few worn spots. */
    static final float FIRN_LINE = 40.0f;

    /** The ground-up rock flour and stones under and in front of a glacier. */
    static BlockState till() {
        BlockState b = com.ashfall.terrain.TerraBlocks.state(TerraIceCaveBlocks.GLACIAL_TILL);
        return b != null ? b : GRAVEL;
    }

    /** Smooth noise for ragged borders, about -1..1: tongues of 70 blocks with an edge that frays over a dozen, and no single-block specks. */
    static float ragged(NoiseGenerator n, int wx, int wz) {
        return n.noise2(wx / 70.0f + 13.0f, wz / 70.0f - 37.0f) * 0.72f + n.noise2(wx / 17.0f - 5.0f, wz / 17.0f + 83.0f) * 0.28f;
    }

    /**
     * Paints a column of the Arctic's land.
     *
     * @param topY the ground's height, at or over the sea level
     * @param g    what the map holds here
     */
    static void paint(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraArctic.Ground g, int wx, int wz, int topY, int maxDiff, int seaLevel, int minY) {
        int t = topY - seaLevel;
        float slope = TerraColumns.broadGradient(biomes, wx, wz, seaLevel);
        float ragged = ragged(n, wx, wz);
        if (g.ice > 0.3f) {
            paintIce(col, biomes, n, g, wx, wz, topY, t, slope, ragged, seaLevel, minY);
        } else {
            paintLand(col, biomes, n, g, wx, wz, topY, t, slope, ragged, maxDiff, seaLevel, minY);
        }
    }

    /**
     * Whether the wind has worn the snow off the ice: low down toward the sea in patches with frayed edges, higher up only in a few small spots.
     *
     * @param t height over the sea
     */
    private static boolean worn(NoiseGenerator n, int wx, int wz, int t) {
        float low = 1.0f - TerraTerrain.smooth(FIRN_LINE * 0.4f, FIRN_LINE * 1.9f, t);
        return n.noise2(wx / 52.0f + 113.0f, wz / 38.0f + 7.0f) * 0.52f + n.noise2(wx / 15.0f - 9.0f, wz / 11.0f + 61.0f) * 0.34f
                + n.noise2(wx / 4.5f + 3.0f, wz / 4.5f - 7.0f) * 0.24f > 0.60f - 0.56f * low;
    }

    private static boolean rock(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE);
    }

    /** Replaces the rock of a column from {@code from} down over {@code count} blocks. */
    private static void lay(Column col, int from, int count, int minY, BlockState s) {
        for (int y = from; y > from - count && y > minY + 5; y--) {
            if (rock(col.get(y))) col.set(y, s);
        }
    }

    // ------------------------------------------------------------------ glaciers

    private static void paintIce(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraArctic.Ground g, int wx, int wz, int topY, int t, float slope, float ragged,
            int seaLevel, int minY) {
        int thick = Math.max(1, Math.round(g.ice));
        boolean snow = slope < 1.5f && !worn(n, wx, wz, t); // the walls a glacier ends in are bare
        int bottom = Math.max(minY + 6, topY - thick + 1);
        // the ice: pale near the surface, denser and bluer below, in broad bands that show on every cliff and in the crevasses
        float bend = n.noise2(wx / 46.0f + 19.0f, wz / 46.0f - 71.0f) * 7.0f;
        float vein = n.noise2(wx / 11.0f - 45.0f, wz / 11.0f + 9.0f);
        for (int y = topY; y >= bottom; y--) {
            if (!rock(col.get(y))) continue;
            int under = topY - y;
            float band = n.noise1((y + bend) / 6.5f);
            boolean blue = under <= 1 ? slope > 1.2f && vein > 0.3f : band > 0.28f - Math.min(0.55f, under * 0.022f);
            col.set(y, blue ? BLUE : PACKED);
        }
        lay(col, bottom - 1, 2, minY, till());
        if (!snow) return;
        col.set(topY, SNOW);
        if (thick > 9) col.set(topY - 1, SNOW);
        TerraColumns.snowLayers(col, biomes, n, wx, wz, topY, seaLevel);
    }

    // ------------------------------------------------------------------ ice-free ground

    private static void paintLand(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraArctic.Ground g, int wx, int wz, int topY, int t, float slope, float ragged, int maxDiff,
            int seaLevel, int minY) {
        float fine = n.noise2(wx / 6.0f + 3.0f, wz / 6.0f - 8.0f);
        float patch = n.noise2(wx / 19.0f + 53.0f, wz / 19.0f + 17.0f) * 0.75f + n.noise2(wx / 7.0f - 23.0f, wz / 7.0f + 39.0f) * 0.25f;
        // walls and crags stay bare rock, but snow lies on their ledges and in their gullies
        float hollow = Math.max(-1.0f, Math.min(1.5f, TerraColumns.hollow(biomes, wx, wz, seaLevel)));
        if (slope > 1.0f + patch * 0.65f + hollow * 0.30f || maxDiff >= 4) {
            if (t > 8 && slope < 1.9f && patch * 0.62f + ragged * 0.45f + hollow * 0.5f + t / 140.0f > 0.40f) lay(col, topY, 1, minY, SNOW);
            return;
        }
        // the domes are white; downward the snow frays into tongues that follow the hollows, and lone drifts outlast the summer on the coast
        float white = (t + ragged * 16.0f - TerraArctic.SNOW_LINE) / 16.0f - Math.max(0.0f, slope - 0.62f) * 2.2f + hollow * 0.45f + patch * 0.35f;
        boolean oldSnow = t > 3 && slope < 0.8f && patch * 0.62f + ragged * 0.30f + hollow * 0.35f + t / 90.0f > 0.48f;
        if (white > 0.0f || oldSnow) {
            if (white > 0.0f && t > 5 && worn(n, wx, wz, t)) { // the ice under old snow
                lay(col, topY, 3, minY, PACKED);
                return;
            }
            lay(col, topY, 1, minY, SNOW);
            TerraColumns.snowLayers(col, biomes, n, wx, wz, topY, seaLevel);
            return;
        }
        if (g.bare && patch > -0.35f) { // the moraine: what the ice carried lies where it ended
            lay(col, topY, 1, minY, fine > 0.45f ? COBBLE : fine < -0.5f ? ANDESITE : GRAVEL);
            lay(col, topY - 1, 3, minY, till());
            return;
        }
        if (slope > 0.70f + patch * 0.2f) { // scree under the walls
            lay(col, topY, 3, minY, fine > 0.42f ? COBBLE : fine < -0.48f ? ANDESITE : GRAVEL);
            return;
        }
        if (t <= 1 || t <= 3 && patch < 0.1f) { // shingle beach, raised a step or two by old storms
            lay(col, topY, 3, minY, fine > 0.5f ? COBBLE : fine < -0.62f ? ANDESITE : GRAVEL);
            return;
        }
        float outcrop = n.noise2(wx / 27.0f - 119.0f, wz / 27.0f + 67.0f) + fine * 0.18f;
        if (outcrop > 0.62f) return; // bare rock ground smooth by the ice that once covered it
        if (outcrop > 0.54f) {
            lay(col, topY, 2, minY, GRAVEL);
            return;
        }
        BlockState top;
        float green = patch + n.noise2(wx / 90.0f + 7.0f, wz / 90.0f - 3.0f) * 0.45f - t / 160.0f;
        if (green > 0.66f) top = MOSS;
        else if (green > 0.24f) top = GRASS;
        else {
            // stony ground: grey stones and gravel with the brown soil showing through in flecks
            float stones = n.noise2(wx / 11.0f + 87.0f, wz / 11.0f - 29.0f) * 0.55f + fine * 0.45f;
            top = stones > 0.34f ? ANDESITE : stones > -0.12f ? GRAVEL : COARSE;
        }
        lay(col, topY, 1, minY, top);
        lay(col, topY - 1, 1, minY, top == GRAVEL || top == ANDESITE ? GRAVEL : DIRT);
        lay(col, topY - 2, 4, minY, TerraColumns.iw("permafrost", COARSE));
    }
}
