package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Janne (2026-12-23): a solid white sheet with straight edges lay on the grass at the foot of the Emerald Mountains. It was the snow-patch
 * belt under the Emerald snow line: coarse noise on gentle ground joined into one block-snow field 100 blocks wide. Under the line the snow
 * may only come as small tufts, so no connected block-snow area on the low ground may be big.
 */
class TerraEmeraldSnowSheetTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 608;
    private static final int SEA = 63;
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        source = new TerraBiomeSource(TerraLandmarkShareTest.packBiomes().asLookup(), true);
    }

    @Test
    void noWhiteSheetsUnderTheSnowLine() {
        source.initForSeed(5807981371709050635L);
        BlockState[] built = new BlockState[HEIGHT];
        final int step = 2, n = 110, x0 = 7666 - n, z0 = 2695 - n; // the foothills where the sheet was found: 440 x 440 blocks
        boolean[] snow = new boolean[n * n * 4];
        int w = n * 2;
        for (int j = 0; j < w; j++) {
            for (int i = 0; i < w; i++) {
                int x = x0 + i * step, z = z0 + j * step;
                int ground = source.heightAt(x, z, SEA);
                if (ground < SEA + 3 || ground > TerraColumns.emeraldSnowLine(source, x, z, SEA) - 1) continue; // under the line
                // only the Emerald Mountains' own snow rule is under test: other biomes that now lie on the site have their own (the generic snow edge)
                if (!TerraColumns.biomeId(source.getNoiseBiome(x >> 2, ground >> 2, z >> 2, null)).equals("ashfall_terrain:emerald_mountains")) continue;
                TerraColumns.buildColumn(source, null, x, z, MIN_Y, HEIGHT, SEA, built, null);
                snow[j * w + i] = built[ground - MIN_Y].is(Blocks.SNOW_BLOCK);
            }
        }
        int biggest = 0;
        boolean[] seen = new boolean[snow.length];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s = 0; s < snow.length; s++) {
            if (!snow[s] || seen[s]) continue;
            int size = 0;
            seen[s] = true;
            q.add(s);
            while (!q.isEmpty()) {
                int c = q.poll();
                size++;
                int x = c % w, z = c / w;
                int[] nb = {x > 0 ? c - 1 : -1, x < w - 1 ? c + 1 : -1, z > 0 ? c - w : -1, z < w - 1 ? c + w : -1};
                for (int k : nb) if (k >= 0 && snow[k] && !seen[k]) { seen[k] = true; q.add(k); }
            }
            biggest = Math.max(biggest, size);
        }
        System.out.println("EMERALD SNOW SHEET biggest patch under the line: " + biggest * step * step + " blocks2");
        assertTrue(biggest * step * step <= 150, "a white sheet of " + biggest * step * step + " blocks2 under the Emerald snow line");
    }
}
