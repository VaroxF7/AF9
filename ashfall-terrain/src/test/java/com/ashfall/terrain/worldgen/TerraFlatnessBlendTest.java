package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Flat biomes (plains and the like) must rise into the neighbouring hill country over foothills a good ninety blocks wide, not a 32 block ledge. */
class TerraFlatnessBlendTest {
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
    void flatnessFadesOverFoothills() {
        List<Integer> widths = new ArrayList<>();
        long outOfRange = 0;
        for (long seed : new long[] {1L, 42L, 5807981371709050635L}) {
            source.initForSeed(seed);
            for (int z = -6000; z <= 6000; z += 750) {
                int prevState = -1; // 0 flat, 1 not flat, from the grid-free flatness values
                int rampStart = Integer.MIN_VALUE;
                for (int x = -6000; x <= 6000; x++) {
                    float f = source.flatness(x, z);
                    if (f < 0.0f || f > 1.0f) outOfRange++;
                    boolean inRamp = f > 0.03f && f < 0.97f;
                    if (inRamp && rampStart == Integer.MIN_VALUE) rampStart = x;
                    if (!inRamp && rampStart != Integer.MIN_VALUE) {
                        widths.add(x - rampStart);
                        rampStart = Integer.MIN_VALUE;
                    }
                }
            }
        }
        Collections.sort(widths);
        System.out.println("FLATNESS ramps " + widths.size() + " median width " + (widths.isEmpty() ? -1 : widths.get(widths.size() / 2))
                + " p25 " + (widths.isEmpty() ? -1 : widths.get(widths.size() / 4)));
        assertTrue(outOfRange == 0, "flatness must stay in 0..1");
        assertTrue(widths.size() > 20, "the sample should cross many flat/hill borders, saw " + widths.size());
        assertTrue(widths.get(widths.size() / 2) >= 45, "the median foothill ramp should be wide, saw " + widths.get(widths.size() / 2));
    }
}
