package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.config.TerraConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Janne's standing rule: terrain builds up gradually from the coast (beach, plains, foothills, then mountains), never a mountain on the shoreline.
 * Measured on 4 seeds over 330 000 land columns each (stride 24, 18 km square): the highest ground above sea level stayed under 45 + 0.4 x the
 * distance to the coast at every distance (worst case 53 blocks at 25 to 50 blocks from the water, 162 at 400 to 600, 243 inland). This test
 * keeps that profile from regressing (it runs a coarser stride so it takes seconds).
 */
class TerraCoastBuildUpTest {
    private static final int SEA = 63;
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
    void groundRisesGraduallyFromTheCoast() {
        long land = 0;
        long violations = 0;
        int worstExcess = Integer.MIN_VALUE;
        String worst = "";
        int tallest = 0;
        for (long seed : new long[] {1L, 42L, 5807981371709050635L, 777L}) {
            source.initForSeed(seed);
            for (int x = -9000; x <= 9000; x += 48) {
                for (int z = -9000; z <= 9000; z += 48) {
                    float coast = source.coastDistanceAt(x, z);
                    if (coast <= 0.0f || source.isArcticLand(x, z) || source.islandAt(x, z) != null) continue; // the Arctic and the sea islands follow their own maps, cliffs at the water included (TerraArcticTest, TerraIslandsTest)
                    land++;
                    int h = source.heightAt(x, z, SEA) - SEA;
                    if (h > tallest) tallest = h;
                    int excess = Math.round(h - (45.0f + 0.4f * coast));
                    if (excess > worstExcess) {
                        worstExcess = excess;
                        worst = "seed " + seed + " at " + x + "," + z + " coast " + coast + " height " + h;
                    }
                    if (excess > 2) violations++; // the ranges sit exactly on the profile; a 1-2 block shift of the ragged coast moves one column over it
                }
            }
        }
        System.out.println("COASTPROFILE land columns " + land + " tallest " + tallest + " worst excess over 45+0.4d: " + worstExcess + " (" + worst + ")");
        assertTrue(land > 90_000, "the sample should hold plenty of land, saw " + land);
        assertTrue(tallest > 150, "the sample should reach real mountains, tallest " + tallest);
        assertEquals(0, violations, "a mountain too near the coast: " + worst);
    }
}
