package com.ashfall.space;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;

/** Everything that points at a file of ours has to find it, and the pictures stay in the size of the game's own. */
class ResourceTest {
    private static final Path ASSETS = Path.of(System.getProperty("ashfall.resources"), "assets/ashfall_space");
    private static final Path DATA = Path.of(System.getProperty("ashfall.resources"), "data/ashfall_space");

    private static List<Path> files(Path folder, String ending) throws IOException {
        try (var walk = Files.walk(folder)) {
            return walk.filter(p -> p.toString().endsWith(ending)).sorted().toList();
        }
    }

    private static Set<String> missing(List<Path> from, String pattern, java.util.function.Function<String, Path> target) throws IOException {
        Set<String> missing = new TreeSet<>();
        for (Path file : from) {
            var match = Pattern.compile(pattern).matcher(Files.readString(file));
            while (match.find()) {
                if (!Files.exists(target.apply(match.group(1)))) {
                    missing.add(file + " -> " + match.group(1));
                }
            }
        }
        return missing;
    }

    @Test
    void modelsAndTexturesExist() throws IOException {
        assertEquals(Set.of(), missing(files(ASSETS.resolve("blockstates"), ".json"), "\"ashfall_space:([a-z0-9_/]+)\"", n -> ASSETS.resolve("models/" + n + ".json")));
        assertEquals(Set.of(), missing(files(ASSETS.resolve("items"), ".json"), "\"ashfall_space:([a-z0-9_/]+)\"", n -> ASSETS.resolve("models/" + n + ".json")));
        assertEquals(Set.of(), missing(files(ASSETS.resolve("models"), ".json"), "\"ashfall_space:([a-z0-9_/]+)\"", n -> ASSETS.resolve("textures/" + n + ".png")));
    }

    @Test
    void recipesAndLootNameRealItems() throws IOException {
        var from = new java.util.ArrayList<>(files(DATA.resolve("recipe"), ".json"));
        from.addAll(files(DATA.resolve("loot_table"), ".json"));
        assertEquals(Set.of(), missing(from, "\"(?:id|name|[A-Z]|ingredient)\": \"ashfall_space:([a-z0-9_]+)\"", n -> ASSETS.resolve("items/" + n + ".json")));
    }

    @Test
    void bothLanguagesNameTheSameThings() throws IOException {
        assertEquals(JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject().keySet(),
                JsonParser.parseString(Files.readString(ASSETS.resolve("lang/de_de.json"))).getAsJsonObject().keySet());
    }

    @Test
    void blocksAndItemsAreSixteenPixelsWide() throws IOException {
        for (String folder : List.of("textures/block", "textures/item")) {
            for (Path file : files(ASSETS.resolve(folder), ".png")) {
                var image = ImageIO.read(file.toFile());
                assertEquals(16, image.getWidth(), file.toString());
                assertTrue(image.getHeight() == 16 || Files.exists(Path.of(file + ".mcmeta")), file.toString());
            }
        }
    }
}
