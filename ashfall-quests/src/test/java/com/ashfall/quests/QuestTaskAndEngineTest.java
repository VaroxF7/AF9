package com.ashfall.quests;

import com.ashfall.quests.client.QuestGraphCamera;
import com.ashfall.quests.engine.DirtySlotInventoryTracker;
import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.ItemMatcher;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.RewardTable;
import com.ashfall.quests.search.QuestFuzzySearch;
import com.ashfall.quests.team.TeamRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class QuestTaskAndEngineTest {

    @Test
    void completesAllSixTaskTypesAndClaimsAllFourRewardTypes() {
        RewardTable lootTable = new RewardTable(
                "T_LOOT", "t_loot", "Epic Loot", 2, false, false,
                List.of(
                        new RewardTable.Entry(10.0, "ashfall:quantum_alloy", 4, 2, Map.of()),
                        new RewardTable.Entry(5.0, "gtceu:titanium_ingot", 8, 0, Map.of())
                ),
                false
        );

        QuestDefinition qItem = new QuestDefinition(
                "Q_ITEM", 0, 0, 1, null, "Gather Ingots", "Consume 10 steel", List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, false, 0, "linear",
                List.of(new QuestTask.ItemTask("T_ITEM", "Steel", null, false, false,
                        new ItemMatcher.TagMatcher("forge:ingots/steel"), 10, true)),
                List.of(
                        new QuestReward.ItemReward("R_ITEM", null, false, false, "minecraft:diamond", Map.of(), 2, 1),
                        new QuestReward.XpReward("R_XP", null, false, false, 150, 2),
                        new QuestReward.LootReward("R_LOOT", null, true, false, "T_LOOT"),
                        new QuestReward.RandomReward("R_RAND", null, false, false, "T_LOOT")
                )
        );
        QuestDefinition qFluid = new QuestDefinition(
                "Q_FLUID", 2, 0, 1, null, "Distilled Water", null, List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, false, 0, "linear",
                List.of(new QuestTask.FluidTask("T_FLUID", null, null, false, false, "gtceu:distilled_water", 2000)),
                List.of()
        );
        QuestDefinition qAdv = new QuestDefinition(
                "Q_ADV", 4, 0, 1, null, "Presses", null, List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, false, 0, "linear",
                List.of(new QuestTask.AdvancementTask("T_ADV", null, null, false, false, "ae2:main/presses", null)),
                List.of()
        );
        QuestDefinition qDim = new QuestDefinition(
                "Q_DIM", 6, 0, 1, null, "Asteroid Field", null, List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, false, 0, "linear",
                List.of(new QuestTask.DimensionTask("T_DIM", null, null, false, false, "ashfall:asteroid_field")),
                List.of()
        );
        QuestDefinition qCustom = new QuestDefinition(
                "Q_CUSTOM", 8, 0, 1, null, "Crop Mastery", null, List.of(), null, 1,
                List.of(), List.of(), 0, false, false, false, false, false, false, false, false, true, 0, "linear",
                List.of(new QuestTask.CustomTask("T_CUSTOM", "crop", null, false, false, "crop", 3)),
                List.of(new QuestReward.XpReward("R_REPEAT", null, false, false, 50, 0))
        );

        ChapterDefinition ch = new ChapterDefinition(
                "CH1", "core", "G1", 0, "Ashfall Core", List.of(), null, "square", false, "linear",
                List.of(qItem, qFluid, qAdv, qDim, qCustom), List.of(), List.of()
        );
        QuestBook book = new QuestBook(1, "Test", "circle", false, "linear", List.of(), List.of(ch), Map.of("T_LOOT", lootTable));
        TeamRegistry teams = new TeamRegistry();
        QuestProgressEngine engine = new QuestProgressEngine(book, teams, new Random(42L));

        UUID player = UUID.randomUUID();
        teams.ensureSoloTeam(player, "Tester");

        // 1. Item task with consume_items=true (partial then complete)
        var inv1 = List.of(new QuestProgressEngine.InventoryItemView(0, "gtceu:steel_ingot", 4, Set.of("forge:ingots/steel")));
        assertTrue(engine.evaluateInventory(player, inv1, (task, needed) -> Math.min(needed, 4)));
        assertEquals(4L, engine.getProgressForPlayer(player).getTaskProgress("T_ITEM"));
        assertFalse(engine.getProgressForPlayer(player).isQuestCompleted("Q_ITEM"));

        var inv2 = List.of(new QuestProgressEngine.InventoryItemView(0, "gtceu:steel_ingot", 8, Set.of("forge:ingots/steel")));
        assertTrue(engine.evaluateInventory(player, inv2, (task, needed) -> Math.min(needed, 8)));
        assertTrue(engine.getProgressForPlayer(player).isQuestCompleted("Q_ITEM"));

        // 2. Fluid task
        assertTrue(engine.evaluateFluids(player, List.of(
                new QuestProgressEngine.FluidContainerView(1, "gtceu:distilled_water", 1000),
                new QuestProgressEngine.FluidContainerView(2, "gtceu:distilled_water", 1000)
        )));
        assertTrue(engine.getProgressForPlayer(player).isQuestCompleted("Q_FLUID"));

        // 3. Advancement task
        assertTrue(engine.onAdvancementEarned(player, "ae2:main/presses", null));
        assertTrue(engine.getProgressForPlayer(player).isQuestCompleted("Q_ADV"));

        // 4. Dimension task
        assertTrue(engine.onDimensionEntered(player, "ashfall:asteroid_field"));
        assertTrue(engine.getProgressForPlayer(player).isQuestCompleted("Q_DIM"));

        // 5. Custom task + repeatable reset on claim
        assertTrue(engine.advanceCustomTask(player, "crop", 2));
        assertFalse(engine.getProgressForPlayer(player).isQuestCompleted("Q_CUSTOM"));
        assertTrue(engine.advanceCustomTask(player, "crop", 1));
        assertTrue(engine.getProgressForPlayer(player).isQuestCompleted("Q_CUSTOM"));
        assertTrue(engine.claimReward(player, "R_REPEAT").success());
        assertFalse(engine.getProgressForPlayer(player).isQuestCompleted("Q_CUSTOM"),
                "Repeatable quest should reset after claiming its rewards");

        // 6. Claim All skips exclude_from_claim_all (R_LOOT)
        var claimAll = engine.claimAllRewards(player);
        assertTrue(claimAll.success());
        assertTrue(engine.getProgressForPlayer(player).isRewardClaimed(player, "R_ITEM", false));
        assertTrue(engine.getProgressForPlayer(player).isRewardClaimed(player, "R_XP", false));
        assertTrue(engine.getProgressForPlayer(player).isRewardClaimed(player, "R_RAND", false));
        assertFalse(engine.getProgressForPlayer(player).isRewardClaimed(player, "R_LOOT", false),
                "Loot reward marked exclude_from_claim_all must not be claimed by Claim All");

        // Explicitly claim the excluded loot table reward
        var lootRes = engine.claimReward(player, "R_LOOT");
        assertTrue(lootRes.success());
        assertEquals(2, lootRes.grants().size(), "loot_size=2 should grant 2 rolled items");

        // 7. Fuzzy search finds quests by title, task target, and subsequence
        var searchRes = QuestFuzzySearch.search(book, "astfld", s -> s, 5);
        assertFalse(searchRes.isEmpty());
        assertEquals("Q_DIM", searchRes.getFirst().quest().id());

        // 8. Camera fit & zoom-to-cursor math preserves world anchor
        QuestGraphCamera cam = new QuestGraphCamera();
        cam.fitChapter(ch, 800, 600);
        double anchorX = cam.screenToWorldX(300, 0, 800);
        double anchorY = cam.screenToWorldY(250, 0, 600);
        cam.zoomAtScreenPoint(2.0, 300, 250, 0, 0, 800, 600);
        for (int i = 0; i < 60; i++) {
            cam.step(1.0f);
        }
        assertEquals(anchorX, cam.screenToWorldX(300, 0, 800), 1e-2);
        assertEquals(anchorY, cam.screenToWorldY(250, 0, 600), 1e-2);
    }

    @Test
    void dirtySlotTrackerSkipsIdlePlayersAndThrottlesBursts() {
        DirtySlotInventoryTracker tracker = new DirtySlotInventoryTracker(5);
        UUID p1 = UUID.randomUUID();
        AtomicInteger evalCount = new AtomicInteger();

        // Idle player -> 0 evaluations
        assertEquals(0, tracker.flushDue(1, (id, slots) -> evalCount.incrementAndGet()));

        // Mark slot 3 dirty -> evaluates immediately on tick 1
        tracker.markSlotDirty(p1, 3);
        assertEquals(1, tracker.flushDue(1, (id, slots) -> {
            assertNotNull(slots);
            assertTrue(slots.get(3));
            evalCount.incrementAndGet();
        }));
        assertEquals(1, evalCount.get());

        // Burst mutations on ticks 2..5 are coalesced and throttled until tick 6
        tracker.markSlotDirty(p1, 4);
        assertEquals(0, tracker.flushDue(2, (id, slots) -> evalCount.incrementAndGet()));
        tracker.markSlotDirty(p1, 7);
        assertEquals(0, tracker.flushDue(5, (id, slots) -> evalCount.incrementAndGet()));

        assertEquals(1, tracker.flushDue(6, (id, slots) -> {
            assertNotNull(slots);
            assertTrue(slots.get(4));
            assertTrue(slots.get(7));
            evalCount.incrementAndGet();
        }));
        assertEquals(2, evalCount.get());

        // Idle again -> 0 evaluations
        assertEquals(0, tracker.flushDue(12, (id, slots) -> evalCount.incrementAndGet()));
    }
}
