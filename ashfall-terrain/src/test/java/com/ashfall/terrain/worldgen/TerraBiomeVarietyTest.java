package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Walking through the land has to show different biomes: Janne (2026-12-18) saw the same few biomes everywhere. A biome cell is about 3000 blocks wide
 * at the default size and its pool pick used to be one index for the whole cell. This measures, on a registry of vanilla + Biomes O' Plenty only (the pack
 * without Terralith), how many different land biomes a 1500 x 1500 window holds, and that the special rare patches turn up.
 */
class TerraBiomeVarietyTest {
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes(false);
        source = new TerraBiomeSource(registry.asLookup(), true);
    }

    private static String idAt(int x, int z) {
        return source.getBiomeAtBlock(x, z).unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    private static boolean land(String id) {
        return !(id.contains("ocean") || id.contains("river") || id.contains("beach") || id.contains("shore") || id.contains("rocky_ridges"));
    }

    @Test
    void windowsOfLandShowSeveralBiomes() {
        double sum = 0;
        int windows = 0;
        Set<String> rare = new HashSet<>();
        for (long seed : new long[] {5807981371709050635L, 12345L}) {
            source.initForSeed(seed);
            int half = 8000, step = 100, win = 1500 / step, n = 2 * half / step;
            String[][] g = new String[n][n];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) g[i][j] = idAt(-half + i * step, -half + j * step);
            }
            for (int i = 0; i + win <= n; i += win / 2) {
                for (int j = 0; j + win <= n; j += win / 2) {
                    Set<String> s = new HashSet<>();
                    int landCols = 0;
                    for (int a = 0; a < win; a++) {
                        for (int b = 0; b < win; b++) {
                            String id = g[i + a][j + b];
                            if (!land(id)) continue;
                            landCols++;
                            s.add(id);
                        }
                    }
                    if (landCols < win * win * 0.6) continue; // mostly sea: not a land window
                    sum += s.size();
                    windows++;
                }
            }
            for (String[] row : g) {
                for (String id : row) {
                    if (id.endsWith("cherry_grove") || id.endsWith("mystic_grove") || id.endsWith("lavender_field") || id.endsWith("flower_forest")) rare.add(id);
                }
            }
        }
        assertTrue(windows > 20, "too few land windows: " + windows);
        double avg = sum / windows;
        System.out.println("Biome variety: " + String.format("%.2f", avg) + " land biomes per 1500 x 1500 window over " + windows + " windows; rare: " + rare);
        assertTrue(avg <= 26.0, "a land window holds " + avg + " biomes on average: confetti, the patches are far too small");
        assertTrue(avg >= 8.0, "a land window of 1500 x 1500 blocks holds only " + avg + " different biomes on average");
        assertTrue(rare.size() >= 2, "the rare patch biomes do not turn up: " + rare);
    }
}
