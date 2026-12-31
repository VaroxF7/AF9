package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.ashfall.terrain.config.TerraConfig;

/**
 * Janne's worlds had almost no villages: nearly every village start was dropped by the site check. This measures how much
 * of the dry land the village and outpost checks accept (real terrain of several seeds), so the checks cannot silently
 * become that strict again.
 */
class StructureSiteTest {
    private static final int SEA = 63;
    private static final long[] SEEDS = {5807981371709050635L, 1L, 42L, -6370152904327196814L, 987654321L};

    private static TerraBiomeSource source;
    private static TerraChunkGenerator generator;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraConfig.generateCaves = false;
        Registry<Biome> biomes = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(biomes.asLookup(), true);
        generator = new TerraChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()));
    }

    @Test
    void villageAndOutpostSitesAreFoundOnMostDryLand() {
        int land = 0;
        int villageOk = 0;
        int outpostOk = 0;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int x = -3000; x <= 3000; x += 96) {
                for (int z = -3000; z <= 3000; z += 96) {
                    // a structure chunk's centre: skip the ocean, the question is how much dry land is accepted
                    if (TerraColumns.rawHeight(source, x, z, SEA) < SEA + 3) {
                        continue;
                    }
                    land++;
                    if (generator.isFlatDryGroundForVillage(x, z, SEA)) villageOk++;
                    if (generator.isSuitableGroundForOutpost(x, z, SEA)) outpostOk++;
                }
            }
        }
        double villageRate = villageOk / (double) land;
        double outpostRate = outpostOk / (double) land;
        System.out.printf("STRUCTURE SITES dry land positions %d, village sites accepted %.1f%%, outpost sites accepted %.1f%%%n",
                land, villageRate * 100, outpostRate * 100);
        assertTrue(land > 1000, "expected plenty of dry land, got " + land);
        assertTrue(villageRate >= 0.45, "villages are accepted on only " + villageRate * 100 + "% of dry land");
        assertTrue(outpostRate >= 0.25, "outposts are accepted on only " + outpostRate * 100 + "% of dry land");
    }
}
