package com.ashfall.terrain.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Block states put together from solid and see-through models. With Continuity every part is drawn in every layer of the block, so grass on sand became a solid green
 * plate in the full pack; {@code TerraClientInit.renderLayers} gives such a block one layer.
 */
class MixedLayerModelsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/ashfall_terrain");

    @Test
    void everyBlockOfMixedLayersIsKnown() throws IOException {
        Set<String> mixed = new TreeSet<>();
        List<Path> states;
        try (Stream<Path> files = Files.list(ASSETS.resolve("blockstates"))) {
            states = files.filter(f -> f.toString().endsWith(".json")).toList();
        }
        for (Path file : states) {
            JsonObject state = read(file);
            if (!state.has("multipart")) continue;
            Set<String> layers = new HashSet<>();
            for (JsonElement part : state.getAsJsonArray("multipart")) {
                JsonElement apply = part.getAsJsonObject().get("apply");
                for (JsonElement model : apply.isJsonArray() ? apply.getAsJsonArray() : List.of(apply)) layers.add(layer(model.getAsJsonObject().get("model").getAsString()));
            }
            if (layers.size() > 1) mixed.add(file.getFileName().toString().replace(".json", ""));
        }
        assertEquals(new TreeSet<>(Set.of("frostrock", "glacial_till", "rimed_frostrock", "planted_gravel_layer", "planted_sand_layer")), mixed,
                "add the block to TerraClientInit.renderLayers, then to this list");
    }

    /** the layer a model or one of its parents names, or "" */
    private static String layer(String model) throws IOException {
        while (model != null && model.startsWith("ashfall_terrain:")) {
            JsonObject json = read(ASSETS.resolve("models").resolve(model.substring("ashfall_terrain:".length()) + ".json"));
            if (json.has("render_type")) return json.get("render_type").getAsString();
            model = json.has("parent") ? json.get("parent").getAsString() : null;
        }
        return "";
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
