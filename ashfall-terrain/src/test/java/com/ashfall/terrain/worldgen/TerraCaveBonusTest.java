package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.OpenSimplexNoise;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cavern bonus (Tectonic's cheese additive) must grow the caves smoothly from vanilla (0) and never hollow the world out. */
class TerraCaveBonusTest {
    private static final int MIN_Y = -96;
    private static final int SURFACE = 100;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    private static double share(float bonus) {
        float before = TerraConfig.caveCavernBonus;
        TerraConfig.caveCavernBonus = bonus;
        try {
            TerraCaveField field = new TerraCaveField(new OpenSimplexNoise(12345L));
            long cave = 0;
            long total = 0;
            for (int x = 0; x < 400; x += 2) {
                for (int z = 0; z < 400; z += 2) {
                    for (int y = MIN_Y; y <= SURFACE; y += 2) {
                        total++;
                        if (field.isCave(x, y, z, SURFACE, MIN_Y)) cave++;
                    }
                }
            }
            return (double) cave / total;
        } finally {
            TerraConfig.caveCavernBonus = before;
        }
    }

    @Test
    void bonusGrowsTheCavesStepByStep() {
        assertEquals(0.1f, TerraConfig.caveCavernBonus, "the default is the bigger rooms Janne picked (2026-12-15)");
        double s0 = share(0.0f), s1 = share(0.1f), s2 = share(0.25f), s3 = share(0.4f);
        System.out.println("CAVEBONUS share 0: " + s0 + " 0.1: " + s1 + " 0.25: " + s2 + " 0.4: " + s3);
        assertTrue(s0 < s1 && s1 < s2 && s2 < s3, "more bonus, more cave");
        assertTrue(s1 < s0 * 3.0, "0.1 is a clear step, not a different world: " + s1 + " vs " + s0);
        assertTrue(s2 < 0.45, "very large halls still leave most of the rock: " + s2);
    }
}
