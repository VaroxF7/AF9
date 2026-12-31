package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Open plains must not have lone one-block bumps and pits (columns that differ from at least three of their four neighbours). */
class TerraPlainsBumpsTest {
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(registry.asLookup(), true);
    }

    @Test
    void plainsHaveFewLoneBumps() {
        long columns = 0, lone = 0, steps = 0;
        for (long seed : new long[] {1L, 42L, 5807981371709050635L}) {
            source.initForSeed(seed);
            for (int z0 = -3000; z0 <= 3000; z0 += 500) {
                for (int x0 = -3000; x0 <= 3000; x0 += 500) {
                    int n = 64;
                    int[][] h = new int[n + 2][n + 2];
                    for (int i = 0; i < n + 2; i++) for (int j = 0; j < n + 2; j++) h[i][j] = source.heightAt(x0 + i, z0 + j, 63);
                    for (int i = 1; i <= n; i++) {
                        for (int j = 1; j <= n; j++) {
                            if (h[i][j] < 66 || source.flatness(x0 + i, z0 + j) < 0.95f) continue;
                            columns++;
                            int c = h[i][j], diff = 0;
                            if (h[i + 1][j] != c) diff++;
                            if (h[i - 1][j] != c) diff++;
                            if (h[i][j + 1] != c) diff++;
                            if (h[i][j - 1] != c) diff++;
                            if (diff >= 3) lone++;
                            if (diff >= 1) steps++;
                        }
                    }
                }
            }
        }
        System.out.printf("PLAINS columns %d, lone bumps %.3f%%, step columns %.2f%%%n", columns, 100.0 * lone / Math.max(1, columns), 100.0 * steps / Math.max(1, columns));
        assertTrue(columns > 10000, "sample too small: " + columns);
        assertTrue(lone < columns * 0.004, "too many lone bumps on plains: " + lone + " of " + columns);
    }
}
