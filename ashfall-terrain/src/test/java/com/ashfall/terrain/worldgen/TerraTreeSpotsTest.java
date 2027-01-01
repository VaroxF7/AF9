package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The trees of Terra's own forests must not stand in rows (they did: one in the middle of every chunk), must keep their distance and must be as many as before. */
class TerraTreeSpotsTest {
    private static final long SEED = 5622932462179503306L;
    /** the Hot Springs of the screenshot Janne sent */
    private static final int CX = 128, CZ = -14, N = 36;
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new TerraBiomeSource(TerraLandmarkShareTest.packBiomes(), true);
        source.initForSeed(SEED);
    }

    private static List<int[]> spots() {
        List<int[]> all = new ArrayList<>();
        for (int cx = CX; cx < CX + N; cx++) {
            for (int cz = CZ; cz < CZ + N; cz++) {
                if (TerraHotSprings.is(source.getBiomeAtBlock((cx << 4) + 8, (cz << 4) + 8))) all.addAll(TerraTrees.treeSpots(source, SEED, cx, cz));
            }
        }
        return all;
    }

    @Test
    void noRowsAndNoGrid() {
        List<int[]> all = spots();
        assertTrue(all.size() > 200, "only " + all.size() + " trees");
        int[] x = new int[16], z = new int[16];
        for (int[] s : all) {
            x[s[0] & 15]++;
            z[s[1] & 15]++;
        }
        double even = all.size() / 16.0, worst = 0.0;
        for (int i = 0; i < 16; i++) worst = Math.max(worst, Math.max(Math.abs(x[i] - even), Math.abs(z[i] - even)) / Math.sqrt(even));
        System.out.printf("TREES %d, x in the chunk %s, z %s, %.1f deviations at most%n", all.size(), java.util.Arrays.toString(x), java.util.Arrays.toString(z), worst);
        assertTrue(worst < 4.0, "the trees prefer a line of the chunk");
    }

    @Test
    void circlesDoNotOverlapAcrossChunks() {
        List<int[]> all = spots();
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                int[] a = all.get(i), b = all.get(j);
                assertTrue(Math.hypot(a[0] - b[0], a[1] - b[1]) >= a[3] + b[3], "two trees too close at " + a[0] + " " + a[1]);
            }
        }
    }

    @Test
    void asManyTreesAsBefore() {
        int chunks = 0;
        for (int cx = CX; cx < CX + N; cx++) {
            for (int cz = CZ; cz < CZ + N; cz++) {
                if (TerraHotSprings.is(source.getBiomeAtBlock((cx << 4) + 8, (cz << 4) + 8))) chunks++;
            }
        }
        double each = spots().size() / (double) chunks;
        System.out.printf("TREES %.2f in a chunk of %d%n", each, chunks);
        assertTrue(each > 0.95 && each < 1.35, each + " trees in a chunk, they were 1.05 to 1.17");
    }
}
