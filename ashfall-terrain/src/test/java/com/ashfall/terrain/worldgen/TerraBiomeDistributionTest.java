package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every biome the biome source can place has to actually turn up. The climate noise only reaches about -0.5..0.55 in temperature, so for a long time
 * jungle, snowy taiga, desert and others were nearly unreachable (a pool entry whose own climate lay outside what the noise produces never fits).
 * This samples a wide area of several seeds and requires each land biome of the pack to reach a minimum share of the land columns.
 */
class TerraBiomeDistributionTest {
    /**
     * The least share of land columns (percent) a biome must reach, summed over the seeds. The rarest one is the muskeg with 0.0032 %:
     * the places of the Environmental biomes are kept in the pools, and 1.20.1 gives the same 5 of 154131 columns with that mod installed.
     */
    private static final double MIN_SHARE_PERCENT = 0.003;
    private static final long[] SEEDS = {12345L, 5807981371709050635L, -42L};
    private static final int HALF = 40000;
    private static final int STEP = 200;

    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        source = new TerraBiomeSource(registry, true);
    }

    /** biomes that are water, coast, caves or deliberately not placed: they are not part of the land share rule */
    private static boolean notLand(String id) {
        return id.contains("ocean") || id.contains("river") || id.contains("beach") || id.contains("shore") || id.contains("cave")
                || id.contains("deep_dark") || id.contains("dripstone");
    }

    /** the land biomes of the pack that have to turn up: vanilla and Biomes O' Plenty (the stand-ins of other mods only need to be reachable by chance) */
    private static final Set<String> REQUIRED = new TreeSet<>();

    static {
        for (String v : new String[] {"snowy_plains", "ice_spikes", "snowy_taiga", "taiga", "old_growth_pine_taiga", "plains", "sunflower_plains", "meadow",
                "forest", "birch_forest", "dark_forest", "flower_forest", "savanna", "windswept_savanna", "desert",
                "jungle", "sparse_jungle", "bamboo_jungle", "swamp", "mangrove_swamp", "jagged_peaks", "stony_peaks", "windswept_hills"}) {
            REQUIRED.add("minecraft:" + v);
        }
        for (String b : new String[] {"snowy_coniferous_forest", "snowy_fir_clearing", "snowy_maple_woods", "snowblossom_grove", "wintry_origin_valley",
                "auroral_garden", "coniferous_forest", "fir_clearing", "tundra", "muskeg", "bog", "highland", "moor", "maple_woods", "redwood_forest", "crag",
                "jade_cliffs", "aspen_glade", "field", "forested_field", "grassland", "lavender_field", "mystic_grove", "old_growth_woodland", "orchard",
                "pasture", "prairie", "pumpkin_patch", "seasonal_forest", "woodland", "ominous_woods", "dead_forest", "old_growth_dead_forest",
                "marsh", "wetland", "floodplain", "rainforest", "rocky_rainforest", "tropics", "overgrown_greens", "fungal_jungle", "mediterranean_forest",
                "dryland", "shrubland", "scrubland", "rocky_shrubland", "lush_desert", "wasteland", "wasteland_steppe"}) {
            REQUIRED.add("biomesoplenty:" + b);
        }
        REQUIRED.add("ashfall_terrain:highland_savanna");
    }

    @Test
    void everyLandBiomeReachesAMinimumShare() {
        Map<String, Integer> counts = new TreeMap<>();
        long land = 0;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int x = -HALF; x < HALF; x += STEP) {
                for (int z = -HALF; z < HALF; z += STEP) {
                    Holder<Biome> h = source.getBiomeAtBlock(x, z);
                    String id = h.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
                    if (notLand(id)) continue;
                    land++;
                    counts.merge(id, 1, Integer::sum);
                }
            }
        }
        assertTrue(land > 10000, "too little land sampled: " + land);
        StringBuilder missing = new StringBuilder();
        for (String id : REQUIRED) {
            int c = counts.getOrDefault(id, 0);
            double share = 100.0 * c / land;
            if (share < MIN_SHARE_PERCENT) {
                missing.append(String.format("%n  %s: %.4f%% (%d of %d land columns)", id, share, c, land));
            }
        }
        for (String id : new String[] {"biomesoplenty:muskeg", "biomesoplenty:coniferous_forest", "biomesoplenty:tundra"}) {
            System.out.printf("SHARE %s %.4f%% (%d of %d land columns)%n", id, 100.0 * counts.getOrDefault(id, 0) / land, counts.getOrDefault(id, 0), land);
        }
        assertTrue(missing.length() == 0, "biomes below " + MIN_SHARE_PERCENT + "% of the land:" + missing);
    }
}
