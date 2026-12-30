package com.ashfall.quests;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.ItemMatcher;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestBookJsonCodec;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.SnbtCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class CodecRoundTripTest {

    @Test
    void snbtRoundTripsSyntheticCompoundWithTypedArraysAndNumbers() {
        String sample = """
                {
                    id: "1A2B3C4D5E6F7080"
                    title: "{ashfall.quest.test.title}"
                    x: -3.5d
                    y: 4.25d
                    count: 64L
                    flag: true
                    bytes: [B; 1b, 2b, 3b]
                    nested: {
                        "quoted:key": "hello\\nworld"
                        items: [
                            { id: "ashfall:quantum_wafer", Count: 2b }
                        ]
                    }
                }
                """;
        Map<String, Object> parsed = SnbtCodec.parseCompound(sample);
        assertEquals("1A2B3C4D5E6F7080", parsed.get("id"));
        assertEquals(-3.5d, ((Number) parsed.get("x")).doubleValue(), 1e-9);
        assertEquals(64L, ((Number) parsed.get("count")).longValue());
        assertEquals(Boolean.TRUE, parsed.get("flag"));

        String written = SnbtCodec.write(parsed);
        Map<String, Object> reparsed = SnbtCodec.parseCompound(written);
        assertEquals(parsed, reparsed);
    }

    @Test
    void snbtParserReadsAllRealFtbChaptersAndRoundTrips() throws IOException {
        Path ftbDir = Path.of(System.getProperty("ashfall.quests.ftbSourceDir", "../config/ftbquests/quests"))
                .resolve("chapters");
        assertTrue(Files.isDirectory(ftbDir), "Expected FTB quests source dir at " + ftbDir);

        List<Path> snbtFiles;
        try (Stream<Path> s = Files.list(ftbDir)) {
            snbtFiles = s.filter(p -> p.getFileName().toString().endsWith(".snbt")).sorted().toList();
        }
        assertTrue(snbtFiles.size() >= 36, "Expected at least 36 SNBT chapters");

        for (Path p : snbtFiles) {
            Map<String, Object> parsed = SnbtCodec.parseCompound(Files.readString(p, StandardCharsets.UTF_8));
            assertNotNull(parsed.get("id"), "Missing id in " + p.getFileName());
            String rewritten = SnbtCodec.write(parsed);
            Map<String, Object> reparsed = SnbtCodec.parseCompound(rewritten);
            assertEquals(parsed, reparsed, "SNBT round-trip mismatch in " + p.getFileName());
        }
    }

    @Test
    void migratedAshfallQuestBookLoadsCleanlyAndJsonRoundTrips(@TempDir Path tempDir) throws IOException {
        Path configDir = Path.of(System.getProperty("ashfall.quests.configDir", "../config/ashfall_quests"));
        assertTrue(Files.isRegularFile(configDir.resolve("book.json")),
                "Expected migrated book.json at " + configDir);

        QuestBook loaded = QuestBookJsonCodec.loadFromDirectory(configDir);
        assertEquals(36, loaded.chapters().size());
        assertEquals(1443, loaded.questsById().size());
        assertEquals(1780, loaded.tasksById().size());
        assertEquals(1387, loaded.rewardsById().size());
        assertEquals(44, loaded.linksById().size());
        assertFalse(loaded.chapterGroups().isEmpty());
        assertFalse(loaded.rewardTables().isEmpty());

        // Verify 0 cycles in real migrated quest book
        DependencyGraph graph = new DependencyGraph(loaded);
        assertTrue(graph.findCycles().isEmpty(), "Expected 0 dependency cycles in Ashfall Quest Book");

        // Verify dimension task was remapped from af9:asteroid_field -> ashfall:asteroid_field
        boolean foundAsteroid = loaded.tasksById().values().stream()
                .filter(QuestTask.DimensionTask.class::isInstance)
                .map(QuestTask.DimensionTask.class::cast)
                .anyMatch(dt -> "ashfall:asteroid_field".equals(dt.dimensionId()));
        assertTrue(foundAsteroid, "Expected remapped ashfall:asteroid_field dimension task");

        // Save to temp dir and reload; assert exact parity
        QuestBookJsonCodec.saveToDirectory(loaded, tempDir);
        QuestBook reloaded = QuestBookJsonCodec.loadFromDirectory(tempDir);

        assertEquals(loaded.chapters().size(), reloaded.chapters().size());
        assertEquals(loaded.questsById().size(), reloaded.questsById().size());
        assertEquals(loaded.tasksById().size(), reloaded.tasksById().size());
        assertEquals(loaded.rewardsById().size(), reloaded.rewardsById().size());
        assertEquals(loaded.rewardTables().size(), reloaded.rewardTables().size());

        for (int i = 0; i < loaded.chapters().size(); i++) {
            ChapterDefinition a = loaded.chapters().get(i);
            ChapterDefinition b = reloaded.chapters().get(i);
            assertEquals(a.id(), b.id());
            assertEquals(a.quests().size(), b.quests().size());
            assertEquals(a.questLinks(), b.questLinks());
            assertEquals(a.images(), b.images());
        }
    }

    @Test
    void itemMatcherHandlesAllKinds() {
        var exact = new ItemMatcher.ExactItem("ashfall:circuit_t1", Map.of("tier", 1L), Map.of());
        assertTrue(exact.matches("ashfall:circuit_t1", Set.of(), Map.of("tier", 1L, "extra", true)));
        assertFalse(exact.matches("ashfall:circuit_t1", Set.of(), Map.of("tier", 2L)));

        var tag = new ItemMatcher.TagMatcher("#ae2:glass_cable");
        assertTrue(tag.matches("ae2:fluix_glass_cable", Set.of("ae2:glass_cable")));
        assertFalse(tag.matches("ae2:fluix_glass_cable", Set.of("minecraft:planks")));

        var regex = new ItemMatcher.IdRegexMatcher("^gtceu:.*_battery$");
        assertTrue(regex.matches("gtceu:hv_sodium_battery", Set.of()));
        assertFalse(regex.matches("gtceu:hv_machine_hull", Set.of()));

        var or = new ItemMatcher.OrMatcher(List.of(
                new ItemMatcher.ExactItem("gtceu:salt_dust"),
                new ItemMatcher.ModMatcher("ashfall")
        ));
        assertTrue(or.matches("gtceu:salt_dust", Set.of()));
        assertTrue(or.matches("ashfall:any_item", Set.of()));
        assertFalse(or.matches("minecraft:dirt", Set.of()));
    }
}
