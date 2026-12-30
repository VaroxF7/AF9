package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AshfallBiomeTemperatureTest {
    private static final long[] SEEDS = {12345L, 987654321L, -42L, 20261115L};
    private static final int[] TRANSECT_OFFSETS = {-8000, -2560, 0, 2560, 8000};
    private static final int RANGE = 16000;
    private static final int STEP = 16;

    private static Set<ResourceKey<Biome>> coldBiomes;
    private static Set<ResourceKey<Biome>> hotBiomes;
    private static AshfallBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        coldBiomes = Set.of(
                Biomes.SNOWY_PLAINS, Biomes.ICE_SPIKES, Biomes.SNOWY_TAIGA, Biomes.SNOWY_SLOPES,
                Biomes.FROZEN_PEAKS, Biomes.JAGGED_PEAKS, Biomes.GROVE, Biomes.TAIGA,
                Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA
        );
        hotBiomes = Set.of(
                Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS,
                Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA,
                Biomes.JUNGLE, Biomes.SPARSE_JUNGLE, Biomes.BAMBOO_JUNGLE
        );
        source = new AshfallBiomeSource(VanillaRegistries.createWorldLookup().lookupOrThrow(Registries.BIOME), true);
    }

    private static int tempTier(double temp) {
        if (temp < -0.40) return 0;
        if (temp < -0.15) return 1;
        if (temp < 0.14) return 2;
        if (temp < 0.38) return 3;
        return 4;
    }

    private static ResourceKey<Biome> biomeKey(Holder<Biome> holder) {
        return holder.unwrapKey().orElse(null);
    }

    @Test
    void temperatureTierTransitionsSmoothlyAlongTransects() {
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int fixed : TRANSECT_OFFSETS) {
                int prevTierX = tempTier(source.climateAt(-RANGE, fixed)[0]);
                int prevTierZ = tempTier(source.climateAt(fixed, -RANGE)[0]);
                for (int coord = -RANGE + STEP; coord <= RANGE; coord += STEP) {
                    int tierX = tempTier(source.climateAt(coord, fixed)[0]);
                    assertTrue(Math.abs(tierX - prevTierX) <= 1,
                            "Seed " + seed + " jumped temp tier from " + prevTierX + " to " + tierX
                                    + " along X at (" + coord + ", " + fixed + ")");
                    prevTierX = tierX;

                    int tierZ = tempTier(source.climateAt(fixed, coord)[0]);
                    assertTrue(Math.abs(tierZ - prevTierZ) <= 1,
                            "Seed " + seed + " jumped temp tier from " + prevTierZ + " to " + tierZ
                                    + " along Z at (" + fixed + ", " + coord + ")");
                    prevTierZ = tierZ;
                }
            }
        }
    }

    @Test
    void coldBiomesNeverDirectlyNeighborHotBiomes() {
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int fixed : TRANSECT_OFFSETS) {
                ResourceKey<Biome> prevX = biomeKey(source.getBiomeAtBlock(-RANGE, fixed));
                ResourceKey<Biome> prevZ = biomeKey(source.getBiomeAtBlock(fixed, -RANGE));
                for (int coord = -RANGE + STEP; coord <= RANGE; coord += STEP) {
                    ResourceKey<Biome> curX = biomeKey(source.getBiomeAtBlock(coord, fixed));
                    assertTrue(!isColdHotPair(prevX, curX),
                            "Seed " + seed + " placed " + prevX + " next to " + curX
                                    + " along X at (" + coord + ", " + fixed + ")");
                    prevX = curX;

                    ResourceKey<Biome> curZ = biomeKey(source.getBiomeAtBlock(fixed, coord));
                    assertTrue(!isColdHotPair(prevZ, curZ),
                            "Seed " + seed + " placed " + prevZ + " next to " + curZ
                                    + " along Z at (" + fixed + ", " + coord + ")");
                    prevZ = curZ;
                }
            }
        }
    }

    private static boolean isColdHotPair(ResourceKey<Biome> a, ResourceKey<Biome> b) {
        if (a == null || b == null) return false;
        return (coldBiomes.contains(a) && hotBiomes.contains(b))
                || (hotBiomes.contains(a) && coldBiomes.contains(b));
    }
}
