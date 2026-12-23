package novigen.worldgen;

import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Wisconsin Dells: where the biome turns up, and that the dells are pure functions of seed and position (same for any chunk order and SeedGen). */
class NovigenDellsTest {
    private static NovigenBiomeSource source;
    private static final long SEED = 5807981371709050635L;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes(false);
        source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
    }

    @Test
    void turnsUpInTemperateCountry() {
        int dells = 0, total = 0;
        for (int x = -12000; x < 12000; x += 100) {
            for (int z = -12000; z < 12000; z += 100) {
                total++;
                if (source.getBiomeAtBlock(x, z).unwrapKey().map(k -> k.location().toString()).orElse("?").equals(NovigenDells.ID)) dells++;
            }
        }
        System.out.println("Wisconsin Dells columns " + dells + " of " + total);
        assertTrue(dells > total * 0.003, "too rare: " + dells + " of " + total);
        assertTrue(dells < total * 0.05, "too common: " + dells + " of " + total);
    }

    @Test
    void dellsAreDeterministicAndHaveWaterWallsAndPillars() {
        int found = 0;
        for (int cx = -60; cx < 60 && found < 3; cx++) {
            for (int cz = -60; cz < 60 && found < 3; cz++) {
                NovigenDells.Dell a = NovigenDells.dellOfCell(source, SEED, cx, cz, 63);
                NovigenDells.Dell b = NovigenDells.dellOfCell(source, SEED, cx, cz, 63);
                assertEquals(a, b);
                if (a == null) continue;
                found++;
                var noise = source.getTerrainNoise();
                int water = 0, wall = 0, blend = 0;
                for (int x = a.x() - 150; x <= a.x() + 150; x += 2) {
                    for (int z = a.z() - 150; z <= a.z() + 150; z += 2) {
                        int ground = NovigenColumns.rawHeight(source, x, z, 63);
                        var plan = NovigenDells.plan(noise, a, x, z, ground);
                        if (plan.kind() == 1) water++;
                        if (plan.kind() == 2) wall++;
                        if (plan.kind() == 3) blend++;
                        assertEquals(plan, NovigenDells.plan(noise, a, x, z, ground));
                    }
                }
                System.out.println("DELL " + a.x() + "," + a.z() + " len " + a.len() + " hw " + a.hw() + " water " + a.water() + " rim " + a.rim() + " cells water/wall/blend " + water + "/" + wall + "/" + blend + " pillars " + a.pillars().size());
                assertTrue(water > 300, "a dell has a river: " + water);
                assertTrue(wall > 100, "a dell has walls: " + wall);
                assertTrue(a.rim() >= a.water() + 6);
                assertTrue(a.pillars().size() >= 7);
            }
        }
        assertTrue(found >= 1, "no dell in 14400 cells of the seed");
    }

    @Test
    void strataAreBandedPaleSandstone() {
        java.util.Set<net.minecraft.world.level.block.state.BlockState> seen = new java.util.HashSet<>();
        int sandstone = 0;
        for (int y = 60; y < 120; y++) {
            var s = NovigenDells.stratum(source.getTerrainNoise(), 100, y, 200);
            seen.add(s);
            if (s.is(net.minecraft.world.level.block.Blocks.SANDSTONE)) sandstone++;
        }
        assertTrue(seen.size() >= 2);
        assertTrue(sandstone > 35, "mostly pale sandstone: " + sandstone);
        assertNotNull(seen);
    }
}
