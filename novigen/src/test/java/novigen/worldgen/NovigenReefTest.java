package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.config.NovigenConfig;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reef patches cover a sensible share of the sea and every coral colour is dominant somewhere. */
class NovigenReefTest {
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenConfig.generateCaves = false;
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new NovigenBiomeSource(registry.asLookup(), true);
    }

    @Test
    void reefShareAndColourVariety() {
        var noise = source.getTerrainNoise();
        int reef = 0, total = 0;
        boolean[] seen = new boolean[5];
        for (int x = -6000; x <= 6000; x += 24) {
            for (int z = -6000; z <= 6000; z += 24) {
                total++;
                if (NovigenReef.reefStrength(noise, x, z) > 0.0f) reef++;
                int d = NovigenReef.dominant(noise, x, z, 1);
                assertTrue(d >= 0 && d < 5);
                seen[d] = true;
            }
        }
        float share = reef / (float) total;
        System.out.println("reef share " + share);
        assertTrue(share > 0.25f && share < 0.8f, "reef share " + share);
        for (boolean s : seen) assertTrue(s, "a coral colour is never dominant");
    }
}
