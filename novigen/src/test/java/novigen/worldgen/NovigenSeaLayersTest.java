package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The layers of sand and gravel that smooth the sea floor ({@link NovigenSeaLayers}), and that there is loose ground for them to lie on. */
class NovigenSeaLayersTest {
    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63, REACH = 12_000, MIN_Y = -64, HEIGHT = 384;

    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(SEED);
    }

    private static boolean sea(int x, int z) {
        return NovigenColumns.biomeId(source.getBiomeAtBlock(x, z)).contains("ocean") && source.heightAt(x, z, SEA) < SEA - 3;
    }

    private static int eighths(int x, int z) {
        return NovigenSeaLayers.eighths(source, x, z, source.heightAt(x, z, SEA), SEA);
    }

    /** the top of the ground in eighths of a block */
    private static int top(int x, int z) {
        return source.heightAt(x, z, SEA) * 8 + eighths(x, z);
    }

    @Test
    void stepsOfAWholeBlockBecomeRamps() {
        Random r = new Random(5);
        int pairs = 0, steps = 0, left = 0;
        for (int i = 0; i < 60_000; i++) {
            int x = r.nextInt(2 * REACH) - REACH, z = r.nextInt(2 * REACH) - REACH;
            if (!sea(x, z) || !sea(x + 1, z)) continue;
            int e = eighths(x, z);
            assertTrue(e >= 0 && e <= 8, "eighths " + e);
            assertEquals(e, eighths(x, z));
            pairs++;
            if (Math.abs(source.heightFAt(x, z, SEA) - source.heightFAt(x + 1, z, SEA)) > 0.35f) continue; // a slope or a cliff
            if (source.heightAt(x, z, SEA) == source.heightAt(x + 1, z, SEA)) continue;
            steps++;
            int kind = NovigenSeabed.kind((float) source.climateAt(x, z)[0]);
            if (kind <= NovigenSeabed.LUKEWARM && NovigenOcean.reefRock(source.getTerrainNoise(), kind, x, z) > 0.05f) steps--; // the mounds of the reefs keep their steps
            else if (Math.abs(top(x, z) - top(x + 1, z)) > 3) left++;
        }
        System.out.println("SEA LAYERS pairs " + pairs + ", whole steps on calm ground " + steps + ", still half a block or more " + left);
        assertTrue(steps > 500, "too few steps to tell: " + steps);
        assertTrue(left <= steps / 100, left + " of " + steps + " steps are still steps");
    }

    /** Paint that is meant for land must not leave the sea floor bare stone where its region runs on under the sea, the Highland Savanna's rock included. */
    @Test
    void noBareStoneUnderTheSea() {
        Random r = new Random(6);
        BlockState[] states = new BlockState[HEIGHT];
        int seen = 0, highlands = 0;
        for (int i = 0; i < 40_000; i++) {
            int x = r.nextInt(2 * REACH) - REACH, z = r.nextInt(2 * REACH) - REACH;
            if (!sea(x, z)) continue;
            boolean highland = NovigenTerrain.highlandMask(source.getTerrainNoise(), x, z, source.climateAt(x, z)[0]) > 0.6f;
            if (!highland && seen > 1500) continue;
            NovigenColumns.buildColumn(source, source.getBiomeAtBlock(x, z), x, z, MIN_Y, HEIGHT, SEA, states, null);
            seen++;
            if (highland) highlands++;
            int y = source.heightAt(x, z, SEA);
            assertFalse(states[y - MIN_Y].is(Blocks.STONE), "bare stone at " + x + " " + y + " " + z);
        }
        assertTrue(seen > 1000 && highlands > 20, "too few places to tell: " + seen + ", " + highlands);
    }
}
