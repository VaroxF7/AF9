package novigen.worldgen;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mountains that are carved while the world is made: each is another one, each keeps to the rules, and a number always gives the same one. */
class NovigenMountainTest {
    private static final int SOME = 24;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void everyMountainIsAnotherOneAndKeepsToTheRules() {
        Set<String> outlines = new HashSet<>();
        int lowest = 999, highest = 0;
        long start = System.nanoTime();
        for (int i = 0; i < SOME; i++) {
            NovigenMountain mountain = NovigenMountain.of(i * 0x9E3779B97F4A7C15L);
            NovigenPrefab rock = mountain.get();
            int[] tops = tops(rock);
            int high = Arrays.stream(tops).max().orElse(0);
            lowest = Math.min(lowest, high);
            highest = Math.max(highest, high);
            assertTrue(outlines.add(Arrays.toString(tops)), "twice the same: " + rock);
            assertTrue(mountain.reach() >= rock.reach() && mountain.reach() <= NovigenSandSweptRocks.LARGE_REACH, "it reaches too far: " + rock);
            assertTrue(high > 30 && high < NovigenSandSweptRocks.MAX_HEIGHT - 26, high + " blocks high: " + rock);
            assertTrue(NovigenSandSweptTest.neck(rock) >= 0.55, "top-heavy, " + NovigenSandSweptTest.neck(rock) + ": " + rock);
        }
        System.out.println("MOUNTAIN " + lowest + " to " + highest + " blocks high, " + (System.nanoTime() - start) / 1_000_000 / SOME + " ms each");
        assertTrue(highest - lowest > 20, "all about as high: " + lowest + " to " + highest);
    }

    /** it may be forgotten and carved again while the chunks round it are made: block for block the same */
    @Test
    void aNumberAlwaysGivesTheSameMountain() {
        NovigenMountain mountain = NovigenMountain.of(4711L);
        NovigenPrefab one = mountain.carve(), two = NovigenMountain.of(4711L).carve();
        BlockState[] a = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT], b = new BlockState[a.length];
        int r = one.reach();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                Arrays.fill(a, null);
                Arrays.fill(b, null);
                one.column(3, x, z, 70, 72, a);
                two.column(3, x, z, 70, 72, b);
                assertTrue(Arrays.equals(a, b), "another rock at " + x + "," + z);
            }
        }
        assertEquals(mountain.get(), mountain.get());
    }

    private static int[] tops(NovigenPrefab rock) {
        int r = rock.reach(), n = 2 * r + 1;
        int[] out = new int[n * n];
        BlockState[] column = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        for (int i = 0; i < out.length; i++) {
            Arrays.fill(column, null);
            rock.column(0, i / n - r, i % n - r, 70, 70, column);
            for (int y = column.length - 1; y > 0 && out[i] == 0; y--) if (column[y] != null) out[i] = y;
        }
        return out;
    }
}
