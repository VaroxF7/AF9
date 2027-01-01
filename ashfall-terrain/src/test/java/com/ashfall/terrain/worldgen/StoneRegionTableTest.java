package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.TerraRocks;

/** The stone region tables: every rock exists, climates pick their own rocks mostly, and some far rocks turn up. */
class StoneRegionTableTest {
    private static Set<String> allRocks() {
        Set<String> s = new HashSet<>();
        for (String[] g : new String[][] {TerraRocks.IGNEOUS_INTRUSIVE, TerraRocks.IGNEOUS_EXTRUSIVE, TerraRocks.SEDIMENTARY, TerraRocks.METAMORPHIC}) {
            for (String r : g) s.add(r);
        }
        return s;
    }

    @Test
    void climateGroups() {
        assertEquals(TerraRockLayers.COLD, TerraRockLayers.groupOf(-0.5, 0.0));
        assertEquals(TerraRockLayers.DESERT, TerraRockLayers.groupOf(0.5, -0.3));
        assertEquals(TerraRockLayers.TEMPERATE, TerraRockLayers.groupOf(0.0, 0.2));
    }

    @Test
    void desertIsClayLimeConglomerate() {
        Set<String> rocks = allRocks();
        int own = 0, n = 20000;
        for (int i = 0; i < n; i++) {
            String r = TerraRockLayers.rockOfRegion(i * 0x9E3779B97F4A7C15L + 12345L, TerraRockLayers.DESERT);
            if (r != null) assertTrue(rocks.contains(r), r);
            if ("claystone".equals(r) || "limestone".equals(r) || "conglomerate".equals(r)) own++;
        }
        assertTrue(own > n * 0.35, "desert own rocks " + own);
    }

    @Test
    void farRocksTurnUpRarely() {
        int graniteInDesert = 0, n = 20000;
        for (int i = 0; i < n; i++) {
            if ("granite".equals(TerraRockLayers.rockOfRegion(i * 0xBF58476D1CE4E5B9L + 7L, TerraRockLayers.DESERT))) graniteInDesert++;
        }
        assertTrue(graniteInDesert > 0 && graniteInDesert < n * 0.06, "granite in desert " + graniteInDesert);
    }
}
