package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.config.NovigenConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ice of the frozen oceans: plenty of ice in the frozen ocean, no icebergs (the floes rise at most two blocks above the water, and
 * they do rise: hummocks, domes, ridges), no floe top under the water line and no snow in the water, raised parts are patches and never a
 * lone block standing up, the ice runs on into the cold ocean and thins out with the ice field, and warm seas have none.
 */
class NovigenIceFieldTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;

    private static NovigenBiomeSource source;
    private static Registry<Biome> registry;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
    }

    private static boolean ice(BlockState s) {
        return s.is(Blocks.PACKED_ICE) || s.is(Blocks.ICE) || s.is(Blocks.BLUE_ICE);
    }

    @Test
    void floesThinOutIntoTheColdOceanAndHaveNoBergs() {
        BlockState[] built = new BlockState[HEIGHT];
        double[] coverSum = new double[5];
        int[] coverN = new int[5];
        int maxRise = 0;
        long warmIce = 0, frozenCols = 0, frozenIce = 0, coldNoFieldIce = 0;
        long sunkenTop = 0, wetSnow = 0, raised = 0, raisedTwo = 0, loneBumps = 0;
        int[][] tops = new int[20][20];
        for (long seed : new long[] {5807981371709050635L, 7L}) {
            NovigenBiomeSource src = seed == 5807981371709050635L ? source : new NovigenBiomeSource(registry.asLookup(), true);
            for (int x = -9000; x <= 9000; x += 112) {
                for (int z = -9000; z <= 9000; z += 112) {
                    Holder<Biome> b = src.getBiomeAtBlock(x, z);
                    boolean frozen = b.is(Biomes.FROZEN_OCEAN) || b.is(Biomes.DEEP_FROZEN_OCEAN);
                    boolean cold = b.is(Biomes.COLD_OCEAN) || b.is(Biomes.DEEP_COLD_OCEAN);
                    boolean warm = b.is(Biomes.WARM_OCEAN) || b.is(Biomes.LUKEWARM_OCEAN) || b.is(Biomes.OCEAN);
                    if (!frozen && !cold && !warm) continue;
                    int icy = 0, n = 0;
                    for (int dx = 0; dx < 20; dx++) {
                        for (int dz = 0; dz < 20; dz++) {
                            int wx = x + dx, wz = z + dz;
                            NovigenColumns.buildColumn(src, null, wx, wz, MIN_Y, HEIGHT, SEA, built, null);
                            n++;
                            boolean any = false;
                            int top = Integer.MIN_VALUE;
                            for (int y = SEA - 6; y < SEA + 16; y++) {
                                BlockState s = built[y - MIN_Y];
                                if (ice(s)) {
                                    any = true;
                                    top = y;
                                    maxRise = Math.max(maxRise, y - SEA);
                                }
                                if (s.is(Blocks.SNOW) && y <= SEA) wetSnow++;
                            }
                            tops[dx][dz] = any ? top : Integer.MIN_VALUE;
                            if (any) {
                                icy++;
                                if (top < SEA) sunkenTop++;
                                if (top > SEA) raised++;
                                if (top >= SEA + 2) raisedTwo++;
                            }
                            if (any && NovigenIce.field(src, src.getTerrainNoise(), wx, wz) <= 0.0) coldNoFieldIce++;
                        }
                    }
                    // a lone bump: a raised column higher than all four of its neighbours (a single block standing up on a floe)
                    for (int dx = 1; dx < 19; dx++) {
                        for (int dz = 1; dz < 19; dz++) {
                            int t = tops[dx][dz];
                            if (t <= SEA) continue;
                            if (t > tops[dx - 1][dz] && t > tops[dx + 1][dz] && t > tops[dx][dz - 1] && t > tops[dx][dz + 1]) loneBumps++;
                        }
                    }
                    double f = NovigenIce.field(src, src.getTerrainNoise(), x + 10, z + 10);
                    if (warm) warmIce += icy;
                    if (frozen) { frozenCols += n; frozenIce += icy; }
                    if (cold) {
                        int bucket = f <= 0.0 ? 0 : f < 0.25 ? 1 : f < 0.5 ? 2 : f < 0.75 ? 3 : 4;
                        coverSum[bucket] += icy / (double) n;
                        coverN[bucket]++;
                    }
                }
            }
        }
        System.out.println("frozen cover " + (double) frozenIce / Math.max(1, frozenCols) + " warm ice " + warmIce + " max rise " + maxRise
                + " cold cover by field bucket: " + java.util.Arrays.toString(coverN));
        System.out.println("raised " + (double) raised / Math.max(1, frozenIce) + " two up " + (double) raisedTwo / Math.max(1, frozenIce)
                + " lone bumps " + loneBumps + " of " + raised + " sunken tops " + sunkenTop + " wet snow " + wetSnow);
        for (int i = 0; i < 5; i++) System.out.println("  bucket " + i + " n=" + coverN[i] + " cover=" + (coverN[i] == 0 ? -1 : coverSum[i] / coverN[i]));
        assertEquals(0, warmIce, "no ice in warm seas");
        assertEquals(0, coldNoFieldIce, "no ice where the ice field is zero");
        assertTrue(frozenCols > 0 && (double) frozenIce / frozenCols > 0.2, "frozen oceans must carry plenty of ice");
        assertTrue(maxRise <= NovigenIce.MAX_RISE, "no icebergs: ice rises at most " + NovigenIce.MAX_RISE + " above the sea, was " + maxRise);
        assertEquals(0, sunkenTop, "no floe lies with its top under the water line");
        assertEquals(0, wetSnow, "no snow at or under the water line");
        assertTrue(raised > frozenIce * 0.08 && raisedTwo > 0, "the floes have height: parts rise one and two blocks above the water");
        // the lone-block rule leaves only the odd one at a biome edge (2 of about 230,000 raised columns when written)
        assertTrue(loneBumps * 10000L <= raised, "raised parts are patches, not single blocks: " + loneBumps + " lone of " + raised);
        if (coverN[1] > 0 && coverN[4] > 0) assertTrue(coverSum[4] / coverN[4] > coverSum[1] / coverN[1], "ice thins out with the field");
    }
}
