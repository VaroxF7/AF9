package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.OpenSimplexNoise;

/** Janne 2026-12-21: mountains were hollowed out by huge caves; now mostly small tunnels with rooms in isolated pockets. */
class TerraMountainCavesTest {
    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    private static final int MIN_Y = -96;

    private static double airShare(long seed, int surface, int yFrom, int yTo) {
        TerraConfig.generateCaves = true;
        TerraCaveField f = new TerraCaveField(new OpenSimplexNoise(seed), seed);
        long air = 0, total = 0;
        for (int x = 0; x < 192; x += 2) {
            for (int z = 0; z < 192; z += 2) {
                for (int y = yFrom; y <= yTo; y += 2) {
                    total++;
                    if (f.isCave(x, y, z, surface, MIN_Y)) air++;
                }
            }
        }
        return air / (double) total;
    }

    @Test
    void mountainsStaySolid() {
        double mountain = 0, lowland = 0;
        for (long seed : new long[] {1L, 2L, 3L, 4L}) {
            mountain += airShare(seed, 230, 60, 190) / 4;
            lowland += airShare(seed, 90, -30, 60) / 4;
        }
        System.out.printf("cave air share: mountain %.1f%%, lowland %.1f%%%n", mountain * 100, lowland * 100);
        assertTrue(mountain < 0.07, "mountain air share " + mountain);
        assertTrue(mountain > 0.005, "mountains still have tunnels " + mountain);
        assertTrue(lowland > 0.02, "lowland still has caves " + lowland);
    }
}
