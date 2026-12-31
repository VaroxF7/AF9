package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.18+ cave biomes have to fill real volumes of the underground, as in vanilla, not rare patches: lush and dripstone caves a sizeable share of
 * the mid underground, deep dark about half of the depth below y=-16, under oceans and low land as well, and never inside the top layer under the
 * surface. Sampled through getNoiseBiome, i.e. exactly what a chunk's biome container is filled with.
 */
class CaveBiomeShareTest {
    private static TerraBiomeSource source;
    private static Method surfaceAt;

    @BeforeAll
    static void bootstrap() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        surfaceAt = TerraBiomeSource.class.getDeclaredMethod("surfaceAt", int.class, int.class);
        surfaceAt.setAccessible(true);
    }

    private static String id(Holder<Biome> h) {
        return h.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    @Test
    void caveBiomesFillTheUnderground() throws Exception {
        long mid = 0, lush = 0, drip = 0, deep = 0, deepDark = 0, lowCols = 0, lowColsWithCave = 0, topLayerCave = 0;
        for (long seed : new long[]{12345L, -42L}) {
            source.initForSeed(seed);
            for (int x = -20000; x < 20000; x += 997) {
                for (int z = -20000; z < 20000; z += 991) {
                    //getNoiseBiome works on 4x4x4 cells: the surface it checks is the one at the cell's corner
                    int surf = (int) surfaceAt.invoke(source, (x >> 2) << 2, (z >> 2) << 2);
                    boolean anyCave = false;
                    for (int y = -92; y <= 76; y += 4) {
                        String b = id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null));
                        boolean cave = b.contains("cave") || b.equals("deep_dark");
                        anyCave |= cave;
                        if (y > surf - 16 && cave) topLayerCave++;
                        if (y > surf - 16 || y > 50) continue;
                        if (y < -16) {
                            deep++;
                            if (b.equals("deep_dark")) deepDark++;
                        } else {
                            mid++;
                            if (b.equals("lush_caves")) lush++;
                            if (b.equals("dripstone_caves")) drip++;
                        }
                    }
                    if (surf < 62) {
                        lowCols++;
                        if (anyCave) lowColsWithCave++;
                    }
                }
            }
        }
        double pl = 100.0 * lush / mid, pd = 100.0 * drip / mid, pdd = 100.0 * deepDark / deep, plow = 100.0 * lowColsWithCave / lowCols;
        System.out.printf("cave biomes: lush %.1f%%, dripstone %.1f%% of the mid underground, deep dark %.1f%% below y=-16, low/ocean columns with a cave biome %.1f%%, top layer hits %d%n",
                pl, pd, pdd, plow, topLayerCave);
        assertTrue(pl > 5 && pl < 40, "lush caves share " + pl);
        assertTrue(pd > 18 && pd < 40, "dripstone caves share " + pd);
        assertTrue(pdd > 3 && pdd < 15, "deep dark share " + pdd);
        assertTrue(plow > 80, "ocean and low land columns must have cave biomes too: " + plow);
        assertTrue(topLayerCave == 0, "cave biome inside the 16 block layer under the surface");
    }
}
