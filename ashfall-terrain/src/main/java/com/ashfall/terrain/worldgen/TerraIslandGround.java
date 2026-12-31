package com.ashfall.terrain.worldgen;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.TerraCaveSlabs;
import com.ashfall.terrain.TerraRocks;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.TerraColumns.Column;

/**
 * The bare ground of the islands of the open sea ({@link TerraIslands}): the rock of their spires, tables, cliffs and mesas, the sand of their beaches and shoals. Every island has
 * one kind of rock for each of its reliefs; it lies in upright ribs in the spires and tables and in thick tilted beds in the terraces and the stepped rims, darker in the hollows, and
 * takes half steps of slabs where it is walked on. Grass, dunes and snow are left to the ordinary surface rules of the biome.
 *
 * <p>Pure functions of the biome source and the position, called from {@link TerraColumns#paintSurface}, so real chunks and SeedGen agree.
 */
final class TerraIslandGround {

    private TerraIslandGround() {}

    private static final BlockState SAND = Blocks.SAND.defaultBlockState(), SANDSTONE = Blocks.SANDSTONE.defaultBlockState(), GRASS = Blocks.GRASS_BLOCK.defaultBlockState(),
            DIRT = Blocks.DIRT.defaultBlockState(), MOSS = Blocks.MOSS_BLOCK.defaultBlockState();

    /** Colder than this the shores are shingle and snow by the rules of their biomes. */
    private static final double SAND_FROM = -0.12;

    private static BlockState rock(String tfc, Block other) {
        BlockState s = TerraRocks.raw(tfc);
        return s != null ? s : other.defaultBlockState();
    }

    /** The rocks: main stone, second stone, what catches the light, and the dark of the hollows. Two of each kind to draw from. */
    private static final class Palettes {
        static final BlockState[][] SPIRES = {
                {rock("phyllite", Blocks.TUFF), rock("shale", Blocks.ANDESITE), rock("gneiss", Blocks.STONE), rock("basalt", Blocks.BASALT)},
                {rock("gabbro", Blocks.ANDESITE), rock("schist", Blocks.TUFF), rock("conglomerate", Blocks.STONE), rock("dolomite", Blocks.DEEPSLATE)}};
        static final BlockState[][] TABLE = {
                {rock("chalk", Blocks.CALCITE), rock("quartzite", Blocks.DIORITE), rock("marble", Blocks.CALCITE), rock("limestone", Blocks.STONE)},
                {rock("limestone", Blocks.CALCITE), rock("chalk", Blocks.DIORITE), rock("chalk", Blocks.CALCITE), rock("slate", Blocks.STONE)}};
        static final BlockState[][] TERRACES = {
                {rock("andesite", Blocks.ANDESITE), rock("dacite", Blocks.STONE), rock("diorite", Blocks.DIORITE), rock("gabbro", Blocks.TUFF)},
                {rock("dacite", Blocks.STONE), rock("gneiss", Blocks.ANDESITE), rock("slate", Blocks.DIORITE), rock("phyllite", Blocks.TUFF)}};
        static final BlockState[][] STEPPED = {
                {rock("limestone", Blocks.CALCITE), rock("quartzite", Blocks.DIORITE), rock("chalk", Blocks.CALCITE), rock("gneiss", Blocks.STONE)},
                {rock("quartzite", Blocks.DIORITE), rock("limestone", Blocks.CALCITE), rock("chalk", Blocks.CALCITE), rock("dacite", Blocks.ANDESITE)}};
        static final BlockState[][] HILLS = {
                {rock("granite", Blocks.GRANITE), rock("rhyolite", Blocks.STONE), rock("quartzite", Blocks.DIORITE), rock("phyllite", Blocks.TUFF)},
                {rock("gneiss", Blocks.STONE), rock("slate", Blocks.ANDESITE), rock("limestone", Blocks.DIORITE), rock("gabbro", Blocks.TUFF)}};

        static BlockState[] of(TerraIslands.Relief relief, long hash) {
            BlockState[][] all = switch (relief) {
                case SPIRES -> SPIRES;
                case TABLE -> TABLE;
                case TERRACES -> TERRACES;
                case STEPPED -> STEPPED;
                case HILLS, MESAS -> HILLS;
            };
            return all[(int) (hash >>> 17 + relief.ordinal() & 1L)];
        }
    }

    /**
     * Paints the rock and the sand of a column.
     *
     * @param topY the top block: the ground, or the water over it
     * @return false where the ordinary rules of the biome have the ground
     */
    static boolean paint(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraIslands.Site s, TerraIslands.Ground g, int wx, int wz, int topY, int seaLevel, int minY) {
        int ground = topY;
        while (ground > minY + 1 && col.get(ground).is(Blocks.WATER)) ground--;
        // the answer for this column is gone as soon as a neighbour is asked for
        boolean stone = g.rock, beach = g.beach, dune = g.dune, stream = g.stream();
        float inland = g.inland, bold = g.bold;
        TerraIslands.Relief relief = g.relief;
        double temp = biomes.climateAt(wx, wz)[0];
        if (ground < topY) {
            // the white sand of the shoals; farther out and under cliffs lies the sea floor of the ocean
            float ragged = n.noise2(wx / 14.0f + 3.0f, wz / 14.0f - 9.0f);
            if (stream || inland < -70.0f + ragged * 18.0f || bold > 0.45f + ragged * 0.2f || topY - ground > 6 || temp < SAND_FROM) return false;
            layer(col, ground, minY, SAND, SANDSTONE, 4);
            return true;
        }
        if (inland <= 0.0f && !stone) return false; // an islet of the ordinary sea
        int w = biomes.heightAt(wx - 1, wz, seaLevel), e = biomes.heightAt(wx + 1, wz, seaLevel), o = biomes.heightAt(wx, wz - 1, seaLevel), u = biomes.heightAt(wx, wz + 1, seaLevel);
        int drop = ground - Math.min(Math.min(w, e), Math.min(o, u)), over = Math.max(Math.max(w, e), Math.max(o, u)) - ground;
        if (dune && drop < 3) return false;
        if (stone || drop >= 3 || inland < 6.0f && bold > 0.6f && drop >= 1) {
            face(col, biomes, n, s, relief, wx, wz, ground, drop, over, seaLevel, minY);
            return true;
        }
        if (beach && temp >= SAND_FROM) {
            layer(col, ground, minY, SAND, SANDSTONE, 4);
            if (ground > seaLevel) TerraColumns.smoothSand(col, biomes, n, wx, wz, ground, seaLevel, false);
            return true;
        }
        return false;
    }

    private static void layer(Column col, int ground, int minY, BlockState top, BlockState under, int depth) {
        for (int y = ground; y >= Math.max(minY + 1, ground - depth); y--) {
            BlockState cur = col.get(y);
            if (cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE)) col.set(y, y == ground ? top : under);
        }
    }

    /** A column of rock, painted down as far as it can be seen from its neighbours. */
    private static void face(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraIslands.Site s, TerraIslands.Relief relief, int wx, int wz, int ground, int drop, int over,
            int seaLevel, int minY) {
        boolean red = relief == TerraIslands.Relief.MESAS;
        BlockState[] stones = red ? null : Palettes.of(relief, s.hash);
        // how far this place lies behind the wall around it: hollows are dark, edges are light
        float hollow = (biomes.heightAt(wx - 2, wz, seaLevel) + biomes.heightAt(wx + 2, wz, seaLevel) + biomes.heightAt(wx, wz - 2, seaLevel) + biomes.heightAt(wx, wz + 2, seaLevel)) * 0.25f - ground;
        for (int y = ground; y >= Math.max(minY + 1, ground - Math.max(3, drop + 2)); y--) {
            BlockState cur = col.get(y);
            if (!cur.is(Blocks.STONE) && !cur.is(Blocks.DEEPSLATE)) continue;
            col.set(y, red ? TerraSandSwept.stratum(n, wx, y, wz) : stone(n, stones, relief, wx, y, wz, hollow));
        }
        // green on the ledges and the flat tops, more of it the wetter the country
        double rain = biomes.climateAt(wx, wz)[1], temp = biomes.climateAt(wx, wz)[0];
        boolean level = drop <= 1 && over <= 4;
        float green = n.noise2(wx / 9.0f + 61.0f, wz / 9.0f - 27.0f) + 0.4f * n.noise2(wx / 3.7f, wz / 3.7f + 5.0f) + (float) rain * 0.7f;
        boolean bare = relief == TerraIslands.Relief.SPIRES || red;
        if (level && ground > seaLevel + 2 && temp > -0.36 && green > (bare ? 0.45f : -0.25f)) {
            BlockState cur = col.get(ground);
            if (!cur.isAir()) {
                col.set(ground, bare && !red && green > 0.8f ? MOSS : GRASS);
                if (!red) col.set(ground - 1, DIRT);
            }
            return;
        }
        if (TerraCaveSlabs.slabOf(col.get(ground).getBlock()) != null) TerraRockyRidges.mountainSlabLip(col, biomes, wx, wz, ground, seaLevel);
    }

    private static BlockState stone(NoiseGenerator n, BlockState[] stones, TerraIslands.Relief relief, int x, int y, int z, float hollow) {
        boolean upright = relief == TerraIslands.Relief.SPIRES || relief == TerraIslands.Relief.TABLE;
        float grain;
        if (upright) {
            grain = n.noise2((x + z * 0.4f) / 5.0f + y / 41.0f, (z - x * 0.4f) / 5.0f + y / 23.0f) + 0.35f * n.noise2((x - z) / 9.0f, y / 7.0f);
        } else {
            // thick beds that lean and bend, broken by patches
            float bed = (y + 0.10f * x - 0.07f * z + 5.0f * n.noise2(x / 47.0f, z / 47.0f + 7.0f) + 1.3f * n.noise2(x / 9.0f, z / 9.0f + y / 6.0f)) / 6.5f;
            grain = 0.75f * n.noise2(bed * 1.7f + 300.0f, 0.5f) + 0.55f * n.noise2((x + y) / 8.0f, (z - y * 0.6f) / 8.0f);
        }
        float dark = grain - 0.16f * Math.min(4.0f, Math.max(-4.0f, hollow));
        if (dark < -0.72f) return stones[3];
        if (dark > 0.86f) return stones[2];
        return grain > 0.22f ? stones[1] : stones[0];
    }
}
