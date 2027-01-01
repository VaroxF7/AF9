package com.ashfall.quests;

import com.ashfall.quests.engine.DependencyGraph;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestFiles;
import com.ashfall.quests.model.SnbtCodec;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Imports whole quest books: the one of this repository, and with {@code -Pashfall.quests.booksDir=<folder>} every
 * instance in that folder.
 */
class FtbImportTest {

    private record Counts(int chapters, int quests, int tasks, int rewards, int links) {
    }

    @Test
    void importsTheBookOfThisRepositoryCompletely() throws IOException {
        Path quests = Path.of(System.getProperty("ashfall.quests.ftbSourceDir", "../config/ftbquests/quests"));
        QuestBook book = check(quests.getParent().getParent());
        assertEquals(new Counts(36, 1443, 1780, 1387, 44), counts(book));
        List<String> untranslated = book.questsById().values().stream().map(QuestDefinition::title)
                .filter(title -> title != null && QuestFiles.TEXT_KEY.matcher(title).matches())
                .filter(title -> !book.settings().texts().containsKey(title.substring(1, title.length() - 1))).toList();
        assertEquals(List.of(), untranslated, "The texts must come from the language files of the pack");
    }

    @TestFactory
    Stream<DynamicTest> importsOtherBooksCompletely() throws IOException {
        String folder = System.getProperty("ashfall.quests.booksDir", "");
        if (folder.isEmpty()) {
            return Stream.empty();
        }
        try (Stream<Path> instances = Files.list(Path.of(folder))) {
            return instances.filter(Files::isDirectory).sorted().toList().stream()
                    .map(instance -> DynamicTest.dynamicTest(instance.getFileName().toString(),
                            () -> check(instance.resolve("config"))));
        }
    }

    private static QuestBook check(Path config) throws IOException {
        QuestFiles files = QuestFiles.find(config);
        assertEquals(QuestFiles.Format.FTB_QUESTS, files.format());
        List<String> problems = new ArrayList<>();
        QuestBook book = files.parse("en_us", problems);
        System.out.println(config + ": " + counts(book) + ", " + book.rewardTables().size() + " tables, "
                + problems.size() + " problems");
        problems.forEach(problem -> System.out.println("  " + problem));
        assertEquals(countRaw(files), counts(book), "Something of the files is missing in the book");

        int cycles = new DependencyGraph(book).findCycles().size();
        System.out.println("  cycles: " + cycles);

        // What a player gets is the same book.
        byte[] packed = files.forLocale("en_us").pack();
        System.out.println("  sent: " + packed.length / 1024 + " KB");
        QuestBook received = QuestFiles.unpack(packed).parse("en_us", new ArrayList<>());
        assertEquals(book.chapters(), received.chapters());
        assertEquals(book.rewardTables(), received.rewardTables());
        return book;
    }

    private static Counts counts(QuestBook book) {
        return new Counts(book.chapters().size(), book.questsById().size(), book.tasksById().size(),
                book.rewardsById().size(), book.linksById().size());
    }

    /** Counts straight in the files, without the importer. */
    private static Counts countRaw(QuestFiles files) {
        int chapters = 0;
        int quests = 0;
        int tasks = 0;
        Set<Object> rewards = new HashSet<>(); // Create Astral has the same reward id twice
        int links = 0;
        for (Map.Entry<String, String> file : files.files().entrySet()) {
            if (!file.getKey().startsWith("chapters/") || !file.getKey().endsWith(".snbt")) {
                continue;
            }
            chapters++;
            Map<String, Object> chapter = SnbtCodec.parseCompound(file.getValue());
            links += list(chapter, "quest_links").size();
            for (Object quest : list(chapter, "quests")) {
                quests++;
                tasks += list(quest, "tasks").size();
                list(quest, "rewards").forEach(reward -> rewards.add(((Map<?, ?>) reward).get("id")));
            }
        }
        return new Counts(chapters, quests, tasks, rewards.size(), links);
    }

    private static List<?> list(Object parent, String key) {
        return ((Map<?, ?>) parent).get(key) instanceof List<?> found ? found : List.of();
    }
}
