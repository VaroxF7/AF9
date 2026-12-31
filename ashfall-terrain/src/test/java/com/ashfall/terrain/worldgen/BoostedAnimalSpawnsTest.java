package com.ashfall.terrain.worldgen;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The extra animal spawn modifiers are well-formed, modest (never more than doubling vanilla's list), creature-only, and their tags exist. */
class BoostedAnimalSpawnsTest {

    private static final List<String> MODIFIERS = List.of("more_pandas_bamboo", "more_pandas_jungle", "more_parrots_jungle",
            "more_parrots_sparse_jungle", "more_parrots_bop", "more_goats_peaks", "more_goats_bop", "more_horses_savanna",
            "more_donkeys_savanna");
    private static final List<String> ANIMALS = List.of("minecraft:panda", "minecraft:parrot", "minecraft:goat", "minecraft:horse", "minecraft:donkey");

    private static JsonObject load(String path) throws Exception {
        try (InputStream in = BoostedAnimalSpawnsTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void modifiersAreWellFormedAndOnlyAddAnimals() throws Exception {
        for (String name : MODIFIERS) {
            JsonObject m = load("/data/ashfall_terrain/neoforge/biome_modifier/" + name + ".json");
            assertEquals("neoforge:add_spawns", m.get("type").getAsString(), name);
            JsonObject s = m.getAsJsonObject("spawners");
            assertTrue(ANIMALS.contains(s.get("type").getAsString()), name);
            int w = s.get("weight").getAsInt();
            assertTrue(w >= 1 && w <= 80, name + " weight " + w);
            JsonElement count = s.get("count");
            if (count.isJsonPrimitive()) assertTrue(count.getAsInt() >= 1, name);
            else assertTrue(count.getAsJsonObject().get("min_inclusive").getAsInt() >= 1
                    && count.getAsJsonObject().get("min_inclusive").getAsInt() <= count.getAsJsonObject().get("max_inclusive").getAsInt(), name);
            JsonElement biomes = m.get("biomes");
            assertNotNull(biomes, name);
            if (biomes.isJsonPrimitive() && biomes.getAsString().startsWith("#ashfall_terrain:")) {
                String tag = biomes.getAsString().substring("#ashfall_terrain:".length());
                JsonObject t = load("/data/ashfall_terrain/tags/worldgen/biome/" + tag + ".json");
                assertTrue(t.getAsJsonArray("values").size() > 0, tag);
                t.getAsJsonArray("values").forEach(v -> assertTrue(!v.getAsJsonObject().get("required").getAsBoolean(), "optional mod biome " + v));
            }
        }
    }
}
