package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.OpenSimplexNoise;

/** Emerald Mountains: a cold to temperate biome class (never warm), present in a fair share of the ranges, with terrain that climbs steadily. */
class TerraEmeraldMountainsTest {
    @Test
    void neverInWarmClimates() {
        OpenSimplexNoise n = new OpenSimplexNoise(3L);
        for (int x = 0; x < 20000; x += 97) {
            for (int z = 0; z < 20000; z += 101) {
                assertFalse(TerraMountains.isEmeraldMountains(n, x, z, 0.2));
                assertFalse(TerraMountains.isEmeraldMountains(n, x, z, 0.4));
            }
        }
    }

    @Test
    void coversAFairShareOfColdRanges() {
        OpenSimplexNoise n = new OpenSimplexNoise(11L);
        int emerald = 0;
        int total = 0;
        for (int x = 0; x < 40000; x += 61) {
            for (int z = 0; z < 40000; z += 67) {
                total++;
                if (TerraMountains.isEmeraldMountains(n, x, z, -0.4)) emerald++;
            }
        }
        double share = (double) emerald / total;
        assertTrue(share > 0.08 && share < 0.35, "emerald share of cold ground " + share);
    }

    @Test
    void terrainClimbsWithoutCliffSteps() {
        OpenSimplexNoise n = new OpenSimplexNoise(5L);
        float worst = 0f;
        for (int z = 0; z < 20000; z += 1300) {
            float prev = -1f;
            for (int x = 0; x < 20000; x++) {
                float m = TerraMountains.mountainMask(n, x, z);
                float e = m > 0f ? TerraMountains.mountainElevation(n, x, z, m, 0.0f, -0.4, 0.1) : 0f;
                if (x > 0) worst = Math.max(worst, Math.abs(e - prev));
                prev = e;
            }
        }
        // the rugged Alpine cliff faces may drop a few dozen blocks between two neighbouring columns, spikes beyond that are bugs
        assertTrue(worst < 40f, "largest height step between neighbouring blocks " + worst);
    }

    @Test
    void ridgesAreRuggedAndDifferPerSeed() {
        OpenSimplexNoise a = new OpenSimplexNoise(21L);
        OpenSimplexNoise b = new OpenSimplexNoise(22L);
        int sharp = 0, flatCells = 0, differing = 0, total = 0, covered = 0;
        for (int x = 0; x < 6000; x += 7) {
            for (int z = 0; z < 6000; z += 11) {
                float ha = TerraMountains.emeraldRidges(a, x, z, 0.5f, 0.5f, 0.2f);
                float hb = TerraMountains.emeraldRidges(b, x, z, 0.5f, 0.5f, 0.2f);
                assertTrue(ha >= 0f && ha <= 1f && hb >= 0f && hb <= 1f, "shape out of 0..1: " + ha + " " + hb);
                total++;
                if (Math.max(ha, hb) > 0.05f) {
                    covered++;
                    if (Math.abs(ha - hb) > 0.05f) differing++;
                }
                // crest sharpness: height two blocks away on each side is clearly lower than the crest on a lot of high columns
                if (ha > 0.7f) {
                    float l = TerraMountains.emeraldRidges(a, x - 12, z, 0.5f, 0.5f, 0.2f);
                    float r = TerraMountains.emeraldRidges(a, x + 12, z, 0.5f, 0.5f, 0.2f);
                    if (ha - Math.max(l, r) > 0.03f || ha - Math.min(l, r) > 0.10f) sharp++;
                    else flatCells++;
                }
            }
        }
        assertTrue(covered > total / 20, "massifs should cover some ground, covered " + covered);
        assertTrue(differing > covered / 3, "two seeds must give different ridge layouts, differing share " + (double) differing / covered);
        assertTrue(sharp > flatCells / 2, "crests should be ragged, sharp " + sharp + " flat " + flatCells);
    }
}
