package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shores follow the water's temperature (gravel on cold coasts, sand on warm ones) and the snow edge on mountains is ragged:
 * the lowest snow and the highest bare ground overlap, and no snow reaches below the tree line.
 */
class TerraShoreSnowEdgeTest {
    private static final int SEA = 63;
    private static TerraBiomeSource source;
    private static Registry<Biome> registry;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        registry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(registry.asLookup(), true);
    }

    @Test
    void coldWaterIsCold() {
        assertTrue(TerraColumns.coldWater(registry.getHolderOrThrow(Biomes.FROZEN_OCEAN)));
        assertTrue(TerraColumns.coldWater(registry.getHolderOrThrow(Biomes.DEEP_COLD_OCEAN)));
        assertFalse(TerraColumns.coldWater(registry.getHolderOrThrow(Biomes.WARM_OCEAN)));
        assertFalse(TerraColumns.coldWater(registry.getHolderOrThrow(Biomes.OCEAN)));
    }

    @Test
    void beachGravelShareFollowsClimate() {
        float coldest = Float.MAX_VALUE, warmest = -Float.MAX_VALUE;
        double tMin = 9, tMax = -9;
        for (int x = -12000; x <= 12000; x += 500) {
            for (int z = -12000; z <= 12000; z += 500) {
                double t = source.climateAt(x, z)[0];
                float g = TerraColumns.beachGravelShare(source, x, z);
                if (t < tMin) { tMin = t; coldest = g; }
                if (t > tMax) { tMax = t; warmest = g; }
            }
        }
        System.out.println("beach gravel threshold: coldest(t=" + tMin + ")=" + coldest + " warmest(t=" + tMax + ")=" + warmest);
        assertTrue(coldest > warmest + 0.5f, "cold coasts must be much more gravel than warm ones");
        assertTrue(coldest <= 0.6f && warmest >= -1.0f); // the formula clamps to [-1, 0.55]: almost no gravel in the heat
    }

    @Test
    void snowEdgeIsRaggedAndStaysAboveTreeLine() {
        var noise = source.getTerrainNoise();
        int snowLow = Integer.MAX_VALUE, bareHigh = Integer.MIN_VALUE, below = 0, checked = 0;
        for (int x = -6000; x < 6000; x += 3) {
            for (int z = -6000; z < 6000; z += 7) {
                int topY = source.heightAt(x, z, SEA);
                if (topY <= SEA + 60 || topY > SEA + 150) continue;
                if (TerraColumns.treeLine(source, x, z, SEA) + 12 < topY - 5) { /* far above the tree line: skip nothing */ }
                String biome = source.getBiomeAtBlock(x, z).unwrapKey().get().location().toString();
                if (biome.equals("ashfall_terrain:emerald_mountains") || biome.equals("ashfall_terrain:ruby_ranges")) continue; // these paint snow by their own line, not by this edge
                float detail = noise.noise2(x * 0.16f, z * 0.16f);
                boolean snow = TerraColumns.snowEdgeCovered(source, noise, x, z, topY, SEA, detail, 1);
                checked++;
                int tl = TerraColumns.treeLine(source, x, z, SEA);
                if (snow) {
                    snowLow = Math.min(snowLow, topY);
                    if (topY < tl) below++;
                } else {
                    bareHigh = Math.max(bareHigh, topY);
                }
            }
        }
        System.out.println("snow edge: checked=" + checked + " lowest snow=" + snowLow + " highest bare=" + bareHigh + " snow under tree line=" + below);
        assertTrue(checked > 1000, "sample found mountains");
        assertTrue(bareHigh > snowLow + 6, "edge is ragged: bare ground reaches above the lowest snow");
        assertTrue(below == 0, "no snow below the tree line");
    }

    @Test
    void coastNotchesAreNarrowAndRare() {
        var noise = source.getTerrainNoise();
        int total = 0, cut = 0, deep = 0;
        float max = 0;
        for (int x = -4000; x < 4000; x += 5) {
            for (int z = -4000; z < 4000; z += 5) {
                float v = TerraColumns.coastNotchForTest(noise, x, z);
                assertTrue(v >= 0.0f && v <= 20.0f, "notch depth in range: " + v);
                total++;
                if (v > 0.5f) cut++;
                if (v > 10.0f) deep++;
                max = Math.max(max, v);
            }
        }
        double share = cut / (double) total;
        System.out.println("coast notches: share of columns cut=" + share + " deep=" + deep / (double) total + " max=" + max);
        assertTrue(share > 0.005 && share < 0.12, "notches are a minority of the ground: " + share);
        assertTrue(max > 19.0f, "some notches reach full depth");
    }
}
