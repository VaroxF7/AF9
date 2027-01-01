package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import java.util.stream.IntStream;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.CellNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;
import org.junit.jupiter.api.Test;

/** What is remembered of a column must be the number that is worked out without remembering anything, in every bit, whoever asked first and from whichever thread. */
class TerraColumnCacheTest {
    /** the same noise as something the cache does not know, so nothing is remembered */
    private static NoiseGenerator plain(OpenSimplexNoise noise) {
        return new NoiseGenerator() {
            @Override public double improvedNoise(double x, double y, double z) { return noise.improvedNoise(x, y, z); }
            @Override public float noise1(float x) { return noise.noise1(x); }
            @Override public float noise2(float x, float y) { return noise.noise2(x, y); }
            @Override public float noise3(float x, float y, float z) { return noise.noise3(x, y, z); }
        };
    }

    private static void compare(NoiseGenerator kept, NoiseGenerator plain, float coast, int x, int z) {
        same(TerraTerrain.mountainMask(plain, x, z), TerraTerrain.mountainMask(kept, x, z), "mountain mask", x, z);
        same(TerraRivers.at(plain, null, x, z).bank(), TerraRivers.at(kept, null, x, z).bank(), "river bank", x, z);
        same(TerraRivers.at(plain, null, x, z).half(), TerraRivers.at(kept, null, x, z).half(), "river width", x, z);
        same(TerraTerrain.effectiveCoast(plain, coast, x, z), TerraTerrain.effectiveCoast(kept, coast, x, z), "coast " + coast, x, z);
    }

    private static void same(float expected, float actual, String what, int x, int z) {
        assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(actual), () -> what + " at " + x + ", " + z + ": " + expected + " and " + actual);
    }

    @Test
    void keepsTheNumbersOfTheFunctions() {
        boolean archipelago = TerraConfig.archipelagoContinents, tectonic = TerraConfig.tectonicTerrain;
        try {
            OpenSimplexNoise noise = new OpenSimplexNoise(5807981371709050635L);
            NoiseGenerator plain = plain(noise);
            for (int config = 0; config < 4; config++) { // one noise field throughout: a setting that changes must not find the numbers of the one before
                TerraConfig.archipelagoContinents = (config & 1) == 0;
                TerraConfig.tectonicTerrain = (config & 2) == 0;
                IntStream.range(0, 48).parallel().forEach(part -> {
                    Random random = new Random(part % 24); // two threads each on the same columns
                    int areaX = (random.nextInt() >> 8) * (part % 3 == 0 ? 1 : 0) + random.nextInt(40000) - 20000;
                    int areaZ = random.nextInt(40000) - 20000;
                    for (int i = 0; i < 1500; i++) {
                        int x = areaX + random.nextInt(70), z = areaZ + random.nextInt(70);
                        compare(noise, plain, random.nextInt(4) == 0 ? -700.0f : random.nextInt(8) * 90.0f - 400.0f, x, z);
                    }
                });
            }
        } finally {
            TerraConfig.archipelagoContinents = archipelago;
            TerraConfig.tectonicTerrain = tectonic;
        }
    }

    @Test
    void worksAtTheEndOfTheWorld() {
        OpenSimplexNoise noise = new OpenSimplexNoise(7L);
        for (int x : new int[] {-29999984, -8388609, -8388608, -8388607, 8388600, 8388607, 8388608, 29999983}) {
            for (int z = -3; z < 4; z++) {
                compare(noise, plain(noise), 50.0f, x, z);
                compare(noise, plain(noise), 50.0f, z, x);
            }
        }
    }

    @Test
    void cellNoiseDoesNotDependOnWhatWasAskedBefore() {
        CellNoise shared = new CellNoise(99L, (short) 0);
        shared.setJitter(0.8);
        IntStream.range(0, 16).parallel().forEach(part -> {
            Random random = new Random(part % 8);
            for (int i = 0; i < 4000; i++) {
                double x = random.nextInt(60000) - 30000, z = random.nextInt(60000) - 30000;
                CellNoise fresh = new CellNoise(99L, (short) 0);
                fresh.setJitter(0.8);
                assertEquals(fresh.noise(x, z, 1.0 / 700.0), shared.noise(x, z, 1.0 / 700.0));
            }
        });
    }
}
