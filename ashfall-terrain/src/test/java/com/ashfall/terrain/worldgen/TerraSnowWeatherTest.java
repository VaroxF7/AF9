package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Janne (2026-12-25): snow on the ground and on bushes far below the snow height in the Ruby Ranges and Pine Slopes, and big white sheets cut
 * off along chunk edges at the foot of the ranges. The game's freeze pass snows by the biome's temperature and height alone, so a biome that is
 * cold at every height was snowed from the foot up;, and the freeze pass runs per chunk.
 */
class TerraSnowWeatherTest {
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
    void coldBiomesAreOnlySnowedFromTheirSnowLineUp() {
        source.initForSeed(5807981371709050635L);
        int low = 0, lowSnowed = 0, high = 0, highSnowed = 0;
        for (int x = -20000; x < 20000; x += 96) {
            for (int z = -20000; z < 20000; z += 96) {
                String id = source.getBiomeAtBlock(x, z).unwrapKey().get().location().toString();
                if (!id.equals("ashfall_terrain:ruby_ranges")) continue;
                int g = source.heightAt(x, z, SEA);
                int line = TerraColumns.emeraldSnowLine(source, x, z, SEA);
                if (g < line - 30) { low++; if (TerraColumns.snowWeather(source, x, z, g, SEA)) lowSnowed++; }
                if (g > line + 5) { high++; if (TerraColumns.snowWeather(source, x, z, g, SEA)) highSnowed++; }
            }
        }
        System.out.println("SNOW WEATHER ruby low " + lowSnowed + "/" + low + " high " + highSnowed + "/" + high);
        assertTrue(low > 20 && high > 20, "test area has no ruby foot and top: " + low + " " + high);
        assertTrue(lowSnowed == 0, "snowed columns far under the line: " + lowSnowed);
        assertTrue(highSnowed == high, "the tops must keep their snow");
    }
}
