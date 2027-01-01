package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ice of the polar seas. Breakaway Ocean: open water with many floes (they rise at most two blocks above the water, and they do rise: hummocks, domes, ridges),
 * no floe top under the water line and no snow in the water, raised parts are patches and never a lone block standing up; the ice runs on into the cold
 * ocean and thins out with the ice field. Arctic Serene: open water with a few floes, and icebergs that reach further down than up. Warm seas have none.
 */
class TerraIceFieldTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes(), true);
    }

    private static boolean ice(BlockState s) {
        return s.is(Blocks.PACKED_ICE) || s.is(Blocks.ICE) || s.is(Blocks.BLUE_ICE);
    }

    @Test
    void theIceOfThePolarSeas() {
        BlockState[] built = new BlockState[HEIGHT];
        double[] coverSum = new double[5];
        int[] coverN = new int[5];
        int maxRise = 0, highestBerg = 0, deepestKeel = 0;
        long warmIce = 0, packCols = 0, packIce = 0, coldNoFieldIce = 0, sereneCols = 0, sereneIce = 0, bergCols = 0;
        long sunkenTop = 0, wetSnow = 0, raised = 0, raisedTwo = 0, loneBumps = 0;
        int[][] tops = new int[20][20];
        for (long seed : new long[] {5807981371709050635L, 7L}) {
            source.initForSeed(seed);
            for (int x = -9000; x <= 9000; x += 188) {
                for (int z = -9000; z <= 9000; z += 188) {
                    Holder<Biome> b = source.getBiomeAtBlock(x, z);
                    String id = TerraColumns.biomeId(b);
                    boolean pack = id.equals("ashfall_terrain:breakaway_ocean"), serene = id.equals("ashfall_terrain:arctic_serene");
                    boolean cold = b.is(Biomes.COLD_OCEAN) || b.is(Biomes.DEEP_COLD_OCEAN);
                    boolean warm = b.is(Biomes.WARM_OCEAN) || b.is(Biomes.LUKEWARM_OCEAN) || b.is(Biomes.OCEAN);
                    if (!pack && !serene && !cold && !warm) continue;
                    double f = TerraIce.field(source, source.getTerrainNoise(), x + 10, z + 10);
                    if (warm && (x / 188 & 3) != 0) continue; // a sample is enough where there is nothing
                    int icy = 0, n = 0, bergs = 0;
                    for (int dx = 0; dx < 20; dx++) {
                        for (int dz = 0; dz < 20; dz++) {
                            int wx = x + dx, wz = z + dz;
                            TerraColumns.buildColumn(source, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                            n++;
                            int top = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE;
                            for (int y = SEA - TerraBergs.DEEPEST_KEEL - 4; y < SEA + TerraBergs.MAX_HEIGHT + 4; y++) {
                                BlockState s = built[y - MIN_Y];
                                if (ice(s)) {
                                    top = y;
                                    bottom = Math.min(bottom, y);
                                }
                                if (s.is(Blocks.SNOW) && y <= SEA) wetSnow++;
                            }
                            boolean any = top != Integer.MIN_VALUE;
                            // the shelf round a berg ends two blocks under the water, floes are at most a few blocks thick
                            boolean berg = any && (top < SEA || top > SEA + TerraIce.MAX_RISE || bottom < SEA - 6);
                            tops[dx][dz] = any && !berg ? top : Integer.MIN_VALUE;
                            if (berg) {
                                bergs++;
                                highestBerg = Math.max(highestBerg, top - SEA);
                                deepestKeel = Math.max(deepestKeel, SEA - bottom);
                                // the glacier of the land carries snow down to under the water line
                                if (top < SEA && top != SEA - 2 && !TerraColumns.biomeId(source.getBiomeAtBlock(wx, wz)).equals("ashfall_terrain:the_arctic")) sunkenTop++;
                            }
                            if (any) icy++;
                            if (any && !berg) {
                                maxRise = Math.max(maxRise, top - SEA);
                                if (pack && top > SEA) raised++;
                                if (pack && top >= SEA + 2) raisedTwo++;
                            }
                            if (any && TerraIce.field(source, source.getTerrainNoise(), wx, wz) <= 0.0) coldNoFieldIce++;
                        }
                    }
                    // a lone bump: a raised column higher than all four of its neighbours (a single block standing up on a floe)
                    for (int dx = 1; dx < 19 && bergs == 0; dx++) {
                        for (int dz = 1; dz < 19; dz++) {
                            int t = tops[dx][dz];
                            if (t <= SEA) continue;
                            if (t > tops[dx - 1][dz] && t > tops[dx + 1][dz] && t > tops[dx][dz - 1] && t > tops[dx][dz + 1]) loneBumps++;
                        }
                    }
                    if (warm) warmIce += icy;
                    if (pack) { packCols += n; packIce += icy - bergs; }
                    if (serene) { sereneCols += n; sereneIce += icy - bergs; bergCols += bergs; }
                    if (cold) {
                        int bucket = f <= 0.0 ? 0 : f < 0.25 ? 1 : f < 0.5 ? 2 : f < 0.75 ? 3 : 4;
                        coverSum[bucket] += icy / (double) n;
                        coverN[bucket]++;
                    }
                }
            }
        }
        source.initForSeed(5807981371709050635L);
        double packCover = (double) packIce / Math.max(1, packCols), sereneCover = (double) sereneIce / Math.max(1, sereneCols);
        System.out.println("ICE breakaway cover " + packCover + " (" + packCols + " columns), serene floes " + sereneCover + " bergs " + (double) bergCols / Math.max(1, sereneCols)
                + " (" + sereneCols + " columns), highest berg " + highestBerg + " deepest keel " + deepestKeel + ", warm ice " + warmIce + ", floes rise " + maxRise);
        System.out.println("ICE raised " + (double) raised / Math.max(1, packIce) + " two up " + (double) raisedTwo / Math.max(1, packIce)
                + " lone bumps " + loneBumps + " of " + raised + " sunken tops " + sunkenTop + " wet snow " + wetSnow);
        for (int i = 0; i < 5; i++) System.out.println("  cold ocean, field bucket " + i + " n=" + coverN[i] + " cover=" + (coverN[i] == 0 ? -1 : coverSum[i] / coverN[i]));
        assertEquals(0, warmIce, "no ice in warm seas");
        assertEquals(0, coldNoFieldIce, "no ice where the ice field is zero");
        assertTrue(packCols > 100_000 && packCover > 0.08 && packCover < 0.33, "floes drift in the Breakaway Ocean, two thirds of it and more are open water: " + packCover);
        assertTrue(sereneCols > 100_000 && sereneCover > 0.002 && sereneCover < 0.15, "Arctic Serene is open water with a few floes: " + sereneCover);
        assertTrue(bergCols > sereneCols * 0.01 && bergCols < sereneCols * 0.12, "icebergs of Arctic Serene: " + bergCols + " of " + sereneCols);
        assertTrue(highestBerg >= 8 && highestBerg <= TerraBergs.MAX_HEIGHT && deepestKeel > highestBerg, "berg height " + highestBerg + ", keel " + deepestKeel);
        assertTrue(maxRise <= TerraIce.MAX_RISE, "floes rise at most " + TerraIce.MAX_RISE + " above the sea, was " + maxRise);
        assertEquals(0, sunkenTop, "no floe lies with its top under the water line");
        assertEquals(0, wetSnow, "no snow at or under the water line");
        assertTrue(raised > packIce * 0.08 && raisedTwo > 0, "the floes have height: parts rise one and two blocks above the water");
        // the lone-block rule leaves only the odd one at a biome edge (2 of about 230,000 raised columns when written, 2 of 17,000 at biome size 4, which has more edges and less ice here)
        assertTrue(loneBumps <= 3 + raised / 10000, "raised parts are patches, not single blocks: " + loneBumps + " lone of " + raised);
        if (coverN[1] > 0 && coverN[4] > 0) assertTrue(coverSum[4] / coverN[4] > coverSum[1] / coverN[1], "ice thins out with the field");
    }
}
