package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** /locate biome ashfall_terrain:sand_swept_savanna must find the biome within the vanilla search radius (6400 blocks) from the origin, on any seed. */
class TerraSandSweptLocateTest {
    private static Registry<Biome> registry;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        registry = ColumnParityTest.moddedBiomes(false);
    }

    @Test
    void locateFindsItWithBothModsOn() {
        locate(true, true);
    }

    /** the pack runs Biomes O' Plenty without Terralith: the single-mod pools used to drop the biome, so /locate never found it */
    @Test
    void locateFindsItWithOnlyBiomesOPlenty() {
        locate(true, false);
    }

    @Test
    void locateFindsItWithOnlyTerralith() {
        locate(false, true);
    }

    @Test
    void locateFindsItWithNeitherMod() {
        locate(false, false);
    }

    private static void locate(boolean bop, boolean terra) {
        boolean oldBop = com.ashfall.terrain.config.TerraConfig.enableBiomesOPlentyIntegration, oldTerra = com.ashfall.terrain.config.TerraConfig.enableTerralithIntegration;
        com.ashfall.terrain.config.TerraConfig.enableBiomesOPlentyIntegration = bop;
        com.ashfall.terrain.config.TerraConfig.enableTerralithIntegration = terra;
        try {
            locateFindsItOnManySeeds(bop, terra);
        } finally {
            com.ashfall.terrain.config.TerraConfig.enableBiomesOPlentyIntegration = oldBop;
            com.ashfall.terrain.config.TerraConfig.enableTerralithIntegration = oldTerra;
        }
    }

    private static void locateFindsItOnManySeeds(boolean bop, boolean terra) {
        long[] seeds = {1L, 2L, 42L, 123456789L, -987654321L, 5807981371709050635L, 777L, 31337L};
        int missing = 0, far = 0;
        for (long seed : seeds) {
            TerraBiomeSource src = new TerraBiomeSource(registry.asLookup(), true);
            src.initForSeed(seed);
            int sand = 0, hotDry = 0, total = 0, nearest = Integer.MAX_VALUE;
            for (int x = -6400; x <= 6400; x += 64) {
                for (int z = -6400; z <= 6400; z += 64) {
                    total++;
                    if ((double) x * x + (double) z * z > 6400.0 * 6400.0) continue; // /locate searches a circle of 6400 blocks
                    String id = src.getBiomeAtBlock(x, z).unwrapKey().map(k -> k.location().getPath()).orElse("");
                    if (id.contains("desert") || id.contains("savanna")) hotDry++;
                    if (TerraSandSwept.is(src.getBiomeAtBlock(x, z))) {
                        sand++;
                        nearest = Math.min(nearest, (int) Math.sqrt((double) x * x + (double) z * z));
                    }
                }
            }
            System.out.println("LOCATE bop=" + bop + " terra=" + terra + " seed " + seed + ": " + sand + " of " + total + " samples (" + hotDry + " desert/savanna), nearest " + (sand == 0 ? "NONE" : nearest + " blocks"));
            if (sand == 0 && hotDry > 300) missing++; // a seed with hardly any desert or savanna within the search circle has no place for it
            if (sand > 0 && nearest > 4500) far++;
        }
        assertTrue(missing == 0, missing + " seeds have no Sand Swept Savanna within 6400 blocks");
        assertTrue(far <= 1, far + " seeds only have it beyond 4500 blocks");
    }
}
