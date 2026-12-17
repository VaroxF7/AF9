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
 * The ice of the frozen oceans: plenty of ice in the frozen ocean, no icebergs (nothing rises high above the water), the ice runs on
 * into the cold ocean and thins out with the ice field, and warm seas have none.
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
                            for (int y = SEA - 6; y < SEA + 16; y++) {
                                if (ice(built[y - MIN_Y])) {
                                    any = true;
                                    maxRise = Math.max(maxRise, y - SEA);
                                }
                            }
                            if (any) icy++;
                            if (any && NovigenIce.field(src, src.getTerrainNoise(), wx, wz) <= 0.0) coldNoFieldIce++;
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
        for (int i = 0; i < 5; i++) System.out.println("  bucket " + i + " n=" + coverN[i] + " cover=" + (coverN[i] == 0 ? -1 : coverSum[i] / coverN[i]));
        assertEquals(0, warmIce, "no ice in warm seas");
        assertEquals(0, coldNoFieldIce, "no ice where the ice field is zero");
        assertTrue(frozenCols > 0 && (double) frozenIce / frozenCols > 0.2, "frozen oceans must carry plenty of ice");
        assertTrue(maxRise <= 6, "no icebergs: ice rises at most " + 6 + " above the sea, was " + maxRise);
        if (coverN[1] > 0 && coverN[4] > 0) assertTrue(coverSum[4] / coverN[4] > coverSum[1] / coverN[1], "ice thins out with the field");
    }
}
