package novigen.worldgen;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Badlands lead-in: banded strata of many colours, soil (grass) between them so trees can stand, and a pure function of the position. */
class NovigenBadlandsLeadInTest {
    private static NovigenBiomeSource source;
    private static final long SEED = 5807981371709050635L;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes(false);
        source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
    }

    private static NovigenColumns.ArrayColumn stoneColumn(int minY, int topY) {
        BlockState[] s = new BlockState[topY - minY + 1];
        java.util.Arrays.fill(s, Blocks.STONE.defaultBlockState());
        return new NovigenColumns.ArrayColumn(s, minY);
    }

    @Test
    void leadInFactorFallsOffTowardTheCore() {
        assertEquals(1.0f, NovigenBadlandsLeadIn.leadInFactor(0.3f), 1e-6);
        assertEquals(0.0f, NovigenBadlandsLeadIn.leadInFactor(NovigenBadlandsLeadIn.CORE_START), 1e-6);
        float prev = 2;
        for (float c = 0.3f; c <= 0.7f; c += 0.02f) {
            float f = NovigenBadlandsLeadIn.leadInFactor(c);
            assertTrue(f <= prev + 1e-6);
            prev = f;
        }
    }

    @Test
    void paintsColouredStrataWithSoilBetween() {
        var noise = source.getTerrainNoise();
        Map<String, Integer> tops = new HashMap<>();
        Map<String, Integer> strata = new HashMap<>();
        for (int x = 0; x < 160; x++) {
            for (int z = 0; z < 160; z++) {
                int topY = 80 + (x / 7 % 3);
                var a = stoneColumn(0, topY);
                var b = stoneColumn(0, topY);
                NovigenBadlandsLeadIn.paint(a, noise, x, z, topY, 0, 63, 0, 0.4f, 0.0f);
                NovigenBadlandsLeadIn.paint(b, noise, x, z, topY, 0, 63, 0, 0.4f, 0.0f);
                assertEquals(a.get(topY), b.get(topY));
                tops.merge(a.get(topY).getBlock().getDescriptionId(), 1, Integer::sum);
                for (int y = topY - 8; y < topY - 3; y++) strata.merge(a.get(y).getBlock().getDescriptionId(), 1, Integer::sum);
            }
        }
        System.out.println("lead-in tops " + tops + " strata " + strata);
        int total = 160 * 160;
        assertTrue(tops.getOrDefault("block.minecraft.grass_block", 0) > total * 0.3, "soil for trees is too rare");
        assertTrue(strata.size() >= 6, "strata should show many colours: " + strata);
        for (int n : strata.values()) assertTrue(n < 160 * 160 * 5 * 0.45, "one stratum colour dominates");
    }
}
