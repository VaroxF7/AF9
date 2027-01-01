package com.ashfall.quests;

import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.QuestProgressEngine.GrantedReward;
import com.ashfall.quests.engine.QuestProgressEngine.InventoryItemView;
import com.ashfall.quests.engine.TeamQuestProgress;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestFiles;
import com.ashfall.quests.model.RewardOptions.AutoClaim;
import com.ashfall.quests.team.TeamRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Small quest books in the formats of FTB Quests, and how they have to behave. */
class FtbBehaviourTest {

    private final UUID player = UUID.randomUUID();
    private QuestBook book;
    private QuestProgressEngine engine;

    private void load(Map<String, String> files) {
        List<String> problems = new ArrayList<>();
        book = new QuestFiles(QuestFiles.Format.FTB_QUESTS, files).parse("en_us", problems);
        assertEquals(List.of(), problems);
        TeamRegistry teams = new TeamRegistry();
        teams.ensureSoloTeam(player, "Tester");
        engine = new QuestProgressEngine(book, teams, new Random(1L));
    }

    private void loadQuests(String quests) {
        load(Map.of("data.snbt", "{ version: 13, progression_mode: \"linear\" }", "chapters/a.snbt",
                "{ id: \"00000000000000C1\", filename: \"a\", title: \"A\", quests: [" + quests + "] }"));
    }

    private static String id(int number) {
        return String.format("%016X", number);
    }

    /** A quest with one checkmark; its task has the number of the quest plus 0x100. */
    private static String quest(int number, String more) {
        return "{ id: \"%s\", x: 0.0d, y: 0.0d, tasks: [{ id: \"%s\", type: \"checkmark\" }] %s }"
                .formatted(id(number), id(number + 0x100), more);
    }

    private boolean check(int quest) {
        return engine.completeCheckmark(player, id(quest + 0x100));
    }

    private boolean done(int quest) {
        return progress().isQuestCompleted(id(quest));
    }

    private TeamQuestProgress progress() {
        return engine.getProgressForPlayer(player);
    }

    private static InventoryItemView item(String id, int count) {
        return new InventoryItemView(0, id, count, Set.of());
    }

    @Test
    void readsTheJson5FilesOfNewVersionsWithSplitLanguageFiles() {
        load(Map.of(
                "data.json5", "{ version: 13, default_quest_shape: 'hexagon', // comment\n }",
                "chapter_groups.json5", "{ chapter_groups: [{ id: '00000000000000D1' }] }",
                "chapters/start.json5", """
                        {
                          id: '00000000000000C1', filename: 'start', group: '00000000000000D1',
                          quests: [{
                            id: '0000000000000001', x: 1.5, y: -2,
                            tasks: [{ id: '0000000000000101', type: 'item',
                                      item: { id: 'minecraft:stone', count: 1 }, count: 64 }],
                            rewards: [{ id: '0000000000000201', type: 'xp', xp: 10 }],
                          }],
                        }
                        """,
                "lang/en_us/chapter_groups.json5", "{ 'chapter_group.00000000000000D1.title': 'Group' }",
                "lang/en_us/chapters/start.json5", """
                        { 'chapter.00000000000000C1.title': 'Start',
                          'quest.0000000000000001.title': 'Stones',
                          'quest.0000000000000001.quest_desc': ['One', '', 'Two'] }
                        """));
        assertEquals("Group", book.chapterGroups().getFirst().title());
        assertEquals("Start", book.chapters().getFirst().title());
        var quest = book.quest(id(1));
        assertEquals("Stones", quest.title());
        assertEquals(List.of("One", "", "Two"), quest.description());
        assertEquals(64L, quest.tasks().getFirst().maxProgress());
        assertEquals("hexagon", quest.effectiveShape(book.chapters().getFirst().defaultQuestShape()));
    }

    @Test
    void findsTheBookAndTheTextsThatThePackKeepsInKubeJs(@TempDir Path game) throws IOException {
        Path chapters = Files.createDirectories(game.resolve("config/ftbquests/quests/chapters"));
        Files.writeString(chapters.resolve("a.snbt"), "{ id: \"00000000000000C1\", title: \"{pack.a}\", quests: [] }");
        Path lang = Files.createDirectories(game.resolve("kubejs/assets/kubejs/lang"));
        Files.writeString(lang.resolve("en_us.json"), "{\"pack.a\": \"Hello\", \"pack.other\": \"Not needed\"}");
        QuestFiles files = QuestFiles.unpack(QuestFiles.find(game.resolve("config")).forLocale("en_us").pack());
        QuestBook read = files.parse("en_us", new ArrayList<>());
        assertEquals(Map.of("pack.a", "Hello"), read.settings().texts());
    }

    @Test
    void dependencyRequirements() {
        loadQuests(quest(1, "") + "," + quest(2, "")
                + "," + quest(3, ", dependencies: [\"" + id(1) + "\", \"" + id(2) + "\"]")
                + "," + quest(4, ", dependencies: [\"" + id(1) + "\", \"" + id(2)
                + "\"], dependency_requirement: \"one_completed\"")
                + "," + quest(5, ", dependencies: [\"" + id(1) + "\", \"" + id(2) + "\"], min_required_dependencies: 1"));
        assertFalse(check(3));
        assertFalse(check(4));
        assertTrue(check(1));
        assertFalse(check(3));
        assertTrue(check(4));
        assertTrue(check(5));
        assertTrue(check(2));
        assertTrue(check(3));
        assertTrue(done(3));
    }

    @Test
    void flexibleQuestsMakeProgressEarlyButCompleteInOrder() {
        loadQuests(quest(1, "") + "," + quest(2, ", dependencies: [\"" + id(1) + "\"], progression_mode: \"flexible\""));
        assertTrue(check(2));
        assertFalse(done(2));
        assertTrue(check(1));
        assertTrue(done(2), "The quest was only waiting for the one before");
    }

    @Test
    void onlyTheFirstOfSeveralExclusiveQuests() {
        loadQuests(quest(1, ", max_completable_deps: 1")
                + "," + quest(2, ", dependencies: [\"" + id(1) + "\"]")
                + "," + quest(3, ", dependencies: [\"" + id(1) + "\"]"));
        assertTrue(check(1));
        assertTrue(check(2));
        assertFalse(check(3));
    }

    @Test
    void optionalTasksAndSequentialTasks() {
        loadQuests("""
                { id: "0000000000000001", require_sequential_tasks: true, tasks: [
                  { id: "0000000000000101", type: "checkmark" }
                  { id: "0000000000000102", type: "checkmark" }
                  { id: "0000000000000103", type: "checkmark", optional_task: true } ] }
                """);
        assertFalse(engine.completeCheckmark(player, id(0x102)));
        assertTrue(engine.completeCheckmark(player, id(0x101)));
        assertTrue(engine.completeCheckmark(player, id(0x102)));
        assertTrue(done(1));
    }

    @Test
    void itemsAreFoundInTheInventoryUnlessTheTaskTakesThem() {
        loadQuests("""
                { id: "0000000000000001", tasks: [
                  { id: "0000000000000101", type: "item", item: "minecraft:stone", count: 10L } ] }
                { id: "0000000000000002", tasks: [
                  { id: "0000000000000102", type: "item", item: "minecraft:stone", count: 10L, consume_items: true } ] }
                """);
        assertTrue(engine.evaluateInventory(player, List.of(item("minecraft:stone", 4), item("minecraft:stone", 3))));
        assertEquals(7L, progress().getTaskProgress(id(0x101)));
        assertFalse(engine.evaluateInventory(player, List.of(item("minecraft:stone", 2))), "Progress never goes back");
        assertTrue(engine.evaluateInventory(player, List.of(item("minecraft:stone", 10))));
        assertTrue(done(1));
        assertFalse(done(2));
        assertTrue(engine.submit(player, book.task(id(0x102)), missing -> missing));
        assertTrue(done(2));
    }

    @Test
    void repeatableQuestsStartAgainAfterTheLastRewardAndTheirCooldown() {
        loadQuests(quest(1, ", can_repeat: true, repeat_cooldown: 3600, rewards: ["
                + "{ id: \"0000000000000201\", type: \"xp\", xp: 5 }"
                + "{ id: \"0000000000000202\", type: \"xp_levels\", xp_levels: 1 }]"));
        assertTrue(check(1));
        assertTrue(engine.claimReward(player, id(0x201)).success());
        assertTrue(done(1), "One reward is left");
        assertTrue(engine.claimReward(player, id(0x202)).success());
        assertFalse(done(1));
        assertFalse(check(1), "The cooldown is running");
        progress().setCooldownUntil(id(1), 0L);
        assertTrue(check(1));
        assertTrue(engine.claimReward(player, id(0x201)).success(), "The rewards can be claimed again");
    }

    @Test
    void rewardTablesChoicesAndAutomaticRewards() {
        load(Map.of("data.snbt", "{ version: 13 }",
                "reward_tables/t.snbt", """
                        { id: "0000000000000300", title: "T", loot_size: 1, rewards: [
                          { item: "minecraft:dirt" } { item: "minecraft:diamond", count: 3 } ] }
                        """,
                "chapters/a.snbt", "{ id: \"00000000000000C1\", quests: [" + quest(1, """
                        , rewards: [
                          { id: "0000000000000201", type: "choice", table_id: 768L }
                          { id: "0000000000000202", type: "item", item: "minecraft:apple", auto: "enabled" }
                          { id: "0000000000000203", type: "random", table_id: 768L }
                          { id: "0000000000000204", type: "item", item: "minecraft:bread", exclude_from_claim_all: true }
                        ]""") + "] }"));
        assertFalse(engine.claimReward(player, id(0x201), 1).success(), "The quest is not done");
        assertTrue(check(1));
        var automatic = engine.claimAutomatic(player, List.of(id(1)), AutoClaim.ENABLED);
        assertEquals(List.of("minecraft:apple"), items(automatic.grants()));
        assertFalse(engine.claimReward(player, id(0x201), 2).success());
        var chosen = engine.claimReward(player, id(0x201), 1);
        assertEquals(List.of("minecraft:diamond"), items(chosen.grants()));
        assertEquals(1, engine.claimAllRewards(player).grants().size(), "Only the random reward is left for everyone");
        engine.setRewardsBlocked(player, true);
        assertFalse(engine.claimReward(player, id(0x204)).success());
        engine.setRewardsBlocked(player, false);
        assertTrue(engine.claimReward(player, id(0x204)).success());
    }

    private static List<String> items(List<GrantedReward> grants) {
        return grants.stream().map(g -> ((GrantedReward.Items) g).itemId()).toList();
    }

    @Test
    void rewardsOfMissingModsStayUnclaimed() {
        loadQuests(quest(1, """
                , rewards: [
                  { id: "0000000000000201", type: "item", item: "missing:thing" }
                  { id: "0000000000000202", type: "item", item: "minecraft:bread" } ]"""));
        engine.setItemExists(item -> !item.startsWith("missing:"));
        assertTrue(check(1));
        assertFalse(engine.claimReward(player, id(0x201)).success());
        assertEquals(List.of("minecraft:bread"), items(engine.claimAllRewards(player).grants()));
        engine.setItemExists(item -> true);
        assertTrue(engine.claimReward(player, id(0x201)).success());
    }

    @Test
    void progressCanBeChangedByCommand() {
        loadQuests(quest(1, "") + "," + quest(2, ", dependencies: [\"" + id(1) + "\"]"));
        assertEquals(1, engine.changeProgress(player, id(2), true));
        assertTrue(done(2));
        assertFalse(done(1));
        assertEquals(2, engine.changeProgress(player, "00000000000000C1", false));
        assertFalse(done(2));
        assertEquals(0, engine.changeProgress(player, "00000000000000FF", true));
    }

    @Test
    void itemFilters() {
        loadQuests("""
                { id: "0000000000000001", tasks: [
                  { id: "0000000000000101", type: "item", item: { id: "itemfilters:or", Count: 1b, tag: { items: [
                      { id: "itemfilters:tag", Count: 1b, tag: { value: "forge:ingots/iron" } }
                      { id: "minecraft:gold_ingot", Count: 1b } ] } } }
                  { id: "0000000000000102", type: "item", item: { id: "itemfilters:weak_nbt", Count: 1b,
                      tag: { value: { Kind: "a" } } } }
                  { id: "0000000000000103", type: "item", item: { id: "ftbfiltersystem:smart_filter", count: 1,
                      components: { "ftbfiltersystem:filter": "and(mod(gtceu)not(item(gtceu:dust)))" } } }
                  { id: "0000000000000104", type: "item", item: { id: "ftbfiltersystem:smart_filter", count: 1,
                      components: { "ftbfiltersystem:filter":
                          "or(nbt(strict:{Kind:\\"(a)\\"})item(minecraft:stick))" } } } ] }
                """);
        assertMatches(0x101, true, "x:iron", Set.of("c:ingots/iron"), Map.of());
        assertMatches(0x101, true, "minecraft:gold_ingot", Set.of(), Map.of());
        assertMatches(0x101, false, "minecraft:copper_ingot", Set.of(), Map.of());
        assertMatches(0x102, true, "x:y", Set.of(), Map.of("Kind", "a", "More", 1));
        assertMatches(0x102, false, "x:y", Set.of(), Map.of("Kind", "b"));
        assertMatches(0x103, true, "gtceu:plate", Set.of(), Map.of());
        assertMatches(0x103, false, "gtceu:dust", Set.of(), Map.of());
        assertMatches(0x104, true, "x:y", Set.of(), Map.of("Kind", "(a)"));
        assertMatches(0x104, false, "x:y", Set.of(), Map.of("Kind", "(a)", "More", 1));
        assertMatches(0x104, true, "minecraft:stick", Set.of(), Map.of());
    }

    private void assertMatches(int task, boolean expected, String item, Set<String> tags, Map<String, Object> data) {
        var matcher = ((com.ashfall.quests.model.QuestTask.ItemTask) book.task(id(task))).matcher();
        assertEquals(expected, matcher.matches(item, tags, data), matcher + " with " + item);
    }
}
