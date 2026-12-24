package novigen.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;
import novigen.worldgen.NovigenColumns.Column;

/**
 * What the sea floors ({@link NovigenOcean}) are made of. Loose ground (sand, coral rubble, gravel, clay, silt, till) lies on everything gentle and
 * bare rock of the ocean's own kind shows on everything steep, painted down the wall as far as it is exposed, so the spires, terraces and ravines read as
 * rock and not as heaps of sand. Under the deeper floors wind flooded caves with openings in the walls and the floor.
 *
 * <p>Pure functions of the biome source and the position, called from {@link NovigenColumns#paintSurface}: real chunks and SeedGen agree.
 */
final class NovigenSeabed {

    private NovigenSeabed() {}

    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState CLAY = Blocks.CLAY.defaultBlockState();
    private static final BlockState MUD = Blocks.MUD.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    /** The oceans, by climate temperature (the order of {@link NovigenOcean#DEEP}). */
    static final int WARM = 0, LUKEWARM = 1, OCEAN = 2, COLD = 3, BREAKAWAY = 4, ARCTIC = 5;

    /** The ocean a climate temperature belongs to. */
    static int kind(float temp) {
        if (temp > NovigenOcean.WARM_FROM) return WARM;
        if (temp > NovigenOcean.LUKEWARM_FROM) return LUKEWARM;
        if (temp > NovigenOcean.OCEAN_FROM) return OCEAN;
        if (temp > NovigenOcean.COLD_FROM) return COLD;
        return temp > NovigenOcean.BREAKAWAY_FROM ? BREAKAWAY : ARCTIC;
    }

    /** As {@link #kind}, with the limits dissolved in patches over some hundred blocks, so no line runs over the floor where two oceans meet. */
    static int kindAt(NoiseGenerator n, int wx, int wz, float temp) {
        float t = temp + n.noise2(wx / 58.0f + 17.0f, wz / 58.0f - 83.0f) * 0.014f + n.noise2(wx / 9.0f - 31.0f, wz / 9.0f + 5.0f) * 0.007f;
        return kind(t);
    }

    /** The rocks of each ocean's walls, in beds from the bottom up. */
    private static final String[][] ROCKS = {
            {"limestone", "limestone", "chalk", "limestone", "dolomite"},     // reef limestone
            {"limestone", "claystone", "limestone", "dolomite", "claystone"}, // pale terraces with warm bands
            {"slate", "shale", null, "shale", "andesite"},                    // dark slate and grey stone under the kelp
            {"basalt", "gabbro", "basalt", "slate", "gabbro"},                // black spires
            {"gneiss", "diorite", "gneiss", "schist", "andesite"},            // what the glaciers brought and scraped bare
            {"slate", "gneiss", "schist", "slate", "gabbro"},
    };

    /** One block of a wall: thick beds that dip and wave, with big soft patches of weathered stone. Never plain stone, which the rock layers would replace. */
    static BlockState rock(NoiseGenerator n, int kind, int wx, int y, int wz) {
        float bend = n.noise2(wx / 130.0f + 41.0f, wz / 130.0f - 9.0f) * 13.0f + n.noise2(wx / 29.0f - 7.0f, wz / 29.0f + 3.0f) * 3.0f;
        int bed = Math.floorMod((int) Math.floor((y + 200 + bend) / 8.0f), 5);
        if (n.noise3(wx / 15.0f + 3.0f, y / 9.0f, wz / 15.0f - 21.0f) > 0.42f) {
            switch (kind) {
                case WARM: return CALCITE;
                case LUKEWARM: return SANDSTONE;
                case OCEAN: return y > 20 ? MOSSY_COBBLE : COBBLE;
                case COLD: return TUFF;
                default: return COBBLE;
            }
        }
        BlockState rock = NovigenRockLayers.stateOf(ROCKS[kind][bed]);
        return rock != null ? rock : kind == WARM ? CALCITE : kind == COLD ? Blocks.SMOOTH_BASALT.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
    }

    /** The floor under open water. */
    static void paint(Column col, NoiseGenerator noise, NovigenBiomeSource biomes, int wx, int wz, int topY, int seaLevel, int minY) {
        int ground = topY;
        while (ground > minY + 1 && col.get(ground).is(Blocks.WATER)) ground--;
        int depth = seaLevel - ground;
        float n1 = noise.noise2(wx * 0.16f + 3.0f, wz * 0.16f - 9.0f);
        float n2 = noise.noise2(wx * 0.045f + 9.0f, wz * 0.045f - 4.0f);
        float temp = (float) biomes.climateAt(wx, wz)[0];
        Holder<Biome> bedBiome = biomes.getBiomeAtBlock(wx, wz);
        BlockState rockyBed = NovigenRockyRidges.is(bedBiome) ? NovigenRockyRidges.seabed(noise, wx, wz, depth, n1, n2) : null;
        if (NovigenBasaltCoast.is(bedBiome)) {
            layers(col, ground, minY, NovigenBasaltCoast.seabed(depth, n1), null, NovigenBasaltCoast.palette().basalt);
            return;
        }
        if (depth <= 6 && NovigenColumns.biomeId(bedBiome).contains("mangrove")) {
            layers(col, ground, minY, MUD, null, DIRT);
            return;
        }
        if (rockyBed != null) {
            // a rocky coast: the granite runs on under the water, gravel in the hollows
            layers(col, ground, minY, rockyBed, null, NovigenRockyRidges.palette().granite);
            return;
        }
        int kind = kindAt(noise, wx, wz, temp);
        // the neighbours' floors: how steep the ground is here, and how far down the wall of this column is open to the water
        int l = biomes.heightAt(wx - 1, wz, seaLevel), r = biomes.heightAt(wx + 1, wz, seaLevel);
        int d = biomes.heightAt(wx, wz - 1, seaLevel), u = biomes.heightAt(wx, wz + 1, seaLevel);
        int low = Math.min(Math.min(l, r), Math.min(d, u));
        float slope = depth < 9 ? 0.0f : NovigenColumns.broadGradient(biomes, wx, wz, seaLevel);
        float bare = 0.92f + n2 * 0.18f + n1 * 0.08f; // soft ground slides off anything steeper than about 45 degrees
        if (slope > bare || depth >= 9 && ground - low >= 3) {
            int down = Math.min(64, Math.max(3, ground - low + 2));
            for (int y = ground; y > ground - down && y > minY + 5; y--) {
                if (isRock(col.get(y))) col.set(y, rock(noise, kind, wx, y, wz));
            }
        } else {
            loose(col, noise, kind, wx, wz, ground, depth, slope, n1, n2, minY);
        }
        if (NovigenConfig.generateSeaCaves && depth > 20) caves(col, noise, kind, wx, wz, ground, seaLevel, minY, (float) biomes.coastDistanceAt(wx, wz));
    }

    private static boolean isRock(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE);
    }

    /** Sand, rubble, gravel and mud, by ocean and depth. */
    private static void loose(Column col, NoiseGenerator noise, int kind, int wx, int wz, int ground, int depth, float slope, float n1, float n2, int minY) {
        // Like vanilla's floors warm water has sand on top and cold water gravel. The other materials lie in the layers below and only show as small spots where
        // the noise pokes them through to the surface, so they can be mined.
        float below = noise.noise2(wx * 0.06f - 21.0f, wz * 0.06f + 14.0f);
        float poke = noise.noise2(wx * 0.30f + 57.0f, wz * 0.30f - 33.0f);
        float broad = noise.noise2(wx / 74.0f - 43.0f, wz / 74.0f + 121.0f) + n1 * 0.22f;
        BlockState top, sub, base = STONE;
        switch (kind) {
            case WARM -> {
                top = SAND;
                sub = below > 0.0f ? CLAY : SAND;
                base = SANDSTONE;
                // coral rubble collects at the foot of the reefs and in the grooves between them
                if (depth > 6 && (slope > 0.42f + n1 * 0.15f || broad > 0.62f)) top = rubble();
            }
            case LUKEWARM -> {
                top = broad > 0.66f && depth > 8 ? CLAY : SAND;
                sub = below > 0.0f ? CLAY : GRAVEL;
                base = SANDSTONE;
                if (slope > 0.6f + n1 * 0.15f) top = GRAVEL;
            }
            case OCEAN -> {
                top = broad > 0.30f || slope > 0.55f + n1 * 0.2f ? GRAVEL : SAND;
                sub = below > 0.0f ? CLAY : GRAVEL;
                if (depth > 10 && broad > 0.62f) top = n1 > 0.25f ? MOSSY_COBBLE : COBBLE; // stony ground, where the kelp holds on
            }
            case COLD -> {
                top = GRAVEL;
                sub = below > 0.0f ? CLAY : GRAVEL;
                if (depth > 92) top = broad > 0.1f ? MUD : silt(); // the ooze of the trenches
                else if (broad > 0.48f) top = n1 > 0.1f ? COBBLE : TUFF;
            }
            case BREAKAWAY -> {
                top = broad > 0.22f ? NovigenArcticGround.till() : GRAVEL;
                sub = below > 0.0f ? CLAY : GRAVEL;
                if (broad < -0.55f) top = CLAY;
                else if (n1 > 0.72f) top = COBBLE;
            }
            default -> {
                top = depth > 70 ? (broad > 0.0f ? silt() : CLAY) : broad > 0.35f ? silt() : GRAVEL;
                sub = CLAY;
                if (depth < 26 && broad < -0.4f) top = COBBLE;
            }
        }
        if (poke > 0.62f && depth < 60) top = sub;
        layers(col, ground, minY, top, sub, base);
    }

    private static void layers(Column col, int ground, int minY, BlockState top, BlockState sub, BlockState base) {
        int idx = 0;
        for (int y = ground; y >= Math.max(minY + 1, ground - 3); y--) {
            if (isRock(col.get(y))) {
                col.set(y, idx == 0 ? top : idx <= 2 ? (sub != null ? sub : top) : base);
                idx++;
            }
        }
    }

    /** What stands for coral rubble where the block is not registered (unit tests). */
    private static BlockState TEST_RUBBLE = GRAVEL;

    /** Coral rubble (broken, bleached branches and shell in sand), or gravel where the block is not registered. */
    static BlockState rubble() {
        BlockState b = novigen.NovigenBlocks.state(novigen.NovigenSeaBlocks.CORAL_RUBBLE);
        return b != null ? b : TEST_RUBBLE;
    }

    /** The black sulphide crust of the hot springs' chimneys. */
    static BlockState chimney() {
        BlockState b = NovigenRockLayers.stateOf("basalt");
        return b != null ? b : Blocks.SMOOTH_BASALT.defaultBlockState();
    }

    /** Immersive Weathering's silt, the soft grey floor of quiet deep water, or clay. */
    static BlockState silt() {
        return NovigenColumns.iw("silt", CLAY);
    }

    // ------------------------------------------------------------------ sea caves

    /** How deep under the floor the caves reach: less than the 24 blocks in which the generator closes every hole of the game's own carvers under water. */
    private static final int CAVE_REACH = 22;
    /** Blocks of the cave's bottom that keep clear of the bedrock and the deep caves. */
    private static final int CAVE_FLOOR = 14;

    /**
     * How much of a sea cave there is at a column, 0 to 1: they lie in fields of a few hundred blocks, only where the floor has fallen away from the coast,
     * so none can drain into the caves of the land.
     */
    private static float caveField(NoiseGenerator n, int wx, int wz, int depth, float coast) {
        if (depth <= 20 || coast > -60.0f) return 0.0f;
        float f = NovigenTerrain.smooth(0.02f, 0.30f, n.noise2(wx / 330.0f + 611.0f, wz / 330.0f - 409.0f));
        return f * NovigenTerrain.smooth(20.0f, 32.0f, depth) * NovigenTerrain.smooth(60.0f, 110.0f, -coast);
    }

    /** Whether a block under a sea floor is hollowed out: winding tunnels, two soft noise sheets where they cross. */
    private static boolean hollow(NoiseGenerator n, int wx, int y, int wz, float field, int ground) {
        float width = 0.17f * field * NovigenTerrain.smooth(CAVE_REACH, CAVE_REACH - 8.0f, ground - y);
        if (width <= 0.02f) return false;
        float a = n.noise3(wx / 47.0f + 71.0f, y / 25.0f + 5.0f, wz / 47.0f - 29.0f);
        if (Math.abs(a) > width) return false;
        float b = n.noise3(wx / 47.0f - 113.0f, y / 25.0f - 41.0f, wz / 47.0f + 87.0f);
        return a * a + b * b < width * width;
    }

    /** Whether the water at a place under a sea floor belongs to a sea cave (what a later step must not fill in again as a carver's hole). */
    static boolean isCave(NovigenBiomeSource biomes, int wx, int y, int wz, int ground, int seaLevel, int minY) {
        if (!NovigenConfig.generateSeaCaves || y > ground || y < Math.max(minY + CAVE_FLOOR, ground - CAVE_REACH)) return false;
        NoiseGenerator n = biomes.getTerrainNoise();
        float field = caveField(n, wx, wz, seaLevel - ground, (float) biomes.coastDistanceAt(wx, wz));
        if (field <= 0.0f) return false;
        if (y > ground - 4) return hollow(n, wx, ground - 4, wz, field, ground) || hollow(n, wx, ground - 1, wz, field, ground);
        return hollow(n, wx, y, wz, field, ground);
    }

    private static void caves(Column col, NoiseGenerator n, int kind, int wx, int wz, int ground, int seaLevel, int minY, float coast) {
        float field = caveField(n, wx, wz, seaLevel - ground, coast);
        if (field <= 0.0f) return;
        int bottom = Math.max(minY + CAVE_FLOOR, ground - CAVE_REACH);
        // a thin roof of loose ground would fall in at the first touch: where a tunnel comes within four blocks of the floor it opens to the sea
        boolean open = hollow(n, wx, ground - 4, wz, field, ground) || hollow(n, wx, ground - 1, wz, field, ground);
        boolean wasOpen = false;
        for (int y = ground; y >= bottom; y--) {
            boolean cave = y > ground - 4 ? open : hollow(n, wx, y, wz, field, ground);
            if (cave) {
                col.set(y, WATER);
            } else if (wasOpen) {
                // the floor of the cave: its own sand or gravel, three blocks deep
                for (int k = 0; k < 2 && y - k >= bottom - 2; k++) {
                    if (k == 0 || !hollow(n, wx, y - k, wz, field, ground)) col.set(y - k, k > 0 ? rock(n, kind, wx, y - k, wz) : kind <= LUKEWARM ? SAND : GRAVEL);
                }
                // loose ground only on solid rock, never hanging over the next tunnel
                if (hollow(n, wx, y - 1, wz, field, ground)) col.set(y, rock(n, kind, wx, y, wz));
            } else if (hollow(n, wx, y - 1, wz, field, ground) && y <= ground - 4) {
                col.set(y, rock(n, kind, wx, y, wz)); // the roof
            }
            wasOpen = cave;
        }
    }
}
