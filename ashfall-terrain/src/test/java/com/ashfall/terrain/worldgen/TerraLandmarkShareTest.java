package com.ashfall.terrain.worldgen;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Janne (2026-12-17): "there are basically no emerald mountains that are actually huge" and "basically no desert to be found". Measured on
 * three seeds (40 x 40 km, the pack's biomes: vanilla, BOP and Terra's own): the Emerald Mountains were 0.3-0.4% of the land with no range
 * bigger than 0.7 km2, the vanilla desert 0.15-1% of the land. This keeps both findable: a real share of the land and big connected ranges.
 */
class TerraLandmarkShareTest {
    private static final long[] SEEDS = {5807981371709050635L, 12345L, -42L};
    private static final int HALF = 16000;
    private static final int STEP = 64;

    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new TerraBiomeSource(packBiomes().asLookup(), true);
    }

    /** vanilla, the BOP stand-ins and Terra's own biomes (the pack has no Terralith, whose arid and mountain pools would change the picks) */
    static Registry<Biome> packBiomes() {
        Registry<Biome> all = ColumnParityTest.moddedBiomes();
        MappedRegistry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        all.holders().forEach(h -> {
            String ns = h.key().location().getNamespace();
            if (!ns.equals("terralith") && !ns.equals("unknownmod")) registry.register(h.key(), h.value(), Lifecycle.stable());
        });
        registry.register(ResourceKey.create(Registries.BIOME, new ResourceLocation("ashfall_terrain", "emerald_mountains")),
                all.getOrThrow(Biomes.JAGGED_PEAKS), Lifecycle.stable());
        registry.freeze();
        return registry;
    }

    private static boolean notLand(String id) {
        return id.contains("ocean") || id.contains("river") || id.contains("beach") || id.contains("shore");
    }

    @Test
    void emeraldRangesAndDesertsAreFindable() {
        int n = 2 * HALF / STEP;
        StringBuilder report = new StringBuilder();
        boolean ok = true;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            boolean[] emerald = new boolean[n * n];
            long land = 0, emeraldCount = 0, desertCount = 0;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    Holder<Biome> b = source.getBiomeAtBlock(-HALF + i * STEP, -HALF + j * STEP);
                    String id = b.unwrapKey().map(k -> k.location().toString()).orElse("?");
                    if (notLand(id)) continue;
                    land++;
                    if (id.equals("ashfall_terrain:emerald_mountains")) {
                        emeraldCount++;
                        emerald[j * n + i] = true;
                    } else if (id.equals("minecraft:desert")) {
                        desertCount++;
                    }
                }
            }
            double emeraldShare = 100.0 * emeraldCount / land, desertShare = 100.0 * desertCount / land;
            double biggestKm2 = biggestPatch(emerald, n) * (double) STEP * STEP / 1.0e6;
            report.append(String.format("%n  seed %d: emerald %.2f%% of land, biggest range %.2f km2, desert %.2f%% of land", seed, emeraldShare,
                    biggestKm2, desertShare));
            ok &= emeraldShare >= 1.5 && biggestKm2 >= 1.0 && desertShare >= 1.5;
        }
        System.out.println("LANDMARKS" + report);
        assertTrue(ok, "Emerald Mountains need >= 1.5% of the land and a range of >= 1.0 km2, the desert >= 1.5% of the land:" + report);
    }

    /**
     * Janne (2026-12-25): the Sand Swept Savanna was "very boring since its very small". It has a region of its own in hot dry country now
     * ({@link TerraBiomeSource#sandSweptRegion}): a real share of the land in patches big enough to hold several mesas, and the desert next to it stays.
     */
    @Test
    void sandSweptSavannaIsBigCountry() {
        int n = 2 * HALF / STEP;
        StringBuilder report = new StringBuilder();
        boolean ok = true;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            boolean[] sand = new boolean[n * n];
            long land = 0, count = 0;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    Holder<Biome> b = source.getBiomeAtBlock(-HALF + i * STEP, -HALF + j * STEP);
                    if (notLand(b.unwrapKey().map(k -> k.location().toString()).orElse("?"))) continue;
                    land++;
                    if (TerraSandSwept.is(b)) {
                        count++;
                        sand[j * n + i] = true;
                    }
                }
            }
            double share = 100.0 * count / land, biggestKm2 = biggestPatch(sand, n) * (double) STEP * STEP / 1.0e6;
            report.append(String.format("%n  seed %d: Sand Swept Savanna %.2f%% of land, biggest patch %.2f km2", seed, share, biggestKm2));
            ok &= share >= 2.0 && share <= 13.0 && biggestKm2 >= 1.0;
        }
        System.out.println("SANDSWEPT" + report);
        assertTrue(ok, "Sand Swept Savanna needs 2 to 13% of the land and a patch of >= 1 km2:" + report);
    }

    /** the biggest 4-connected patch, in cells */
    private static int biggestPatch(boolean[] m, int n) {
        boolean[] seen = new boolean[m.length];
        int best = 0;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s = 0; s < m.length; s++) {
            if (!m[s] || seen[s]) continue;
            int size = 0;
            seen[s] = true;
            q.add(s);
            while (!q.isEmpty()) {
                int c = q.poll();
                size++;
                int x = c % n, z = c / n;
                int[] nb = {x > 0 ? c - 1 : -1, x < n - 1 ? c + 1 : -1, z > 0 ? c - n : -1, z < n - 1 ? c + n : -1};
                for (int k : nb) {
                    if (k >= 0 && m[k] && !seen[k]) {
                        seen[k] = true;
                        q.add(k);
                    }
                }
            }
            best = Math.max(best, size);
        }
        return best;
    }
}
