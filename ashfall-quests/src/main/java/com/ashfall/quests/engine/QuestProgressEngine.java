package com.ashfall.quests.engine;

import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.RewardTable;
import com.ashfall.quests.team.TeamDelta;
import com.ashfall.quests.team.TeamRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Core Ashfall Quest Engine coordinating team-shared task progression, dependency evaluation,
 * per-player reward claiming, and all 9 task/reward types.
 */
public final class QuestProgressEngine {

    /**
     * Lightweight snapshot of an inventory slot for pure-Java evaluation (decoupled from MC ItemStack).
     */
    public record InventoryItemView(
            int slot,
            String itemId,
            int count,
            Set<String> tags,
            Map<String, Object> components
    ) {
        public InventoryItemView(int slot, String itemId, int count, Set<String> tags) {
            this(slot, itemId, count, tags, Map.of());
        }
    }

    /**
     * Lightweight snapshot of a fluid held in a player's carried container (bucket/cell/drum/tank).
     */
    public record FluidContainerView(int slot, String fluidId, long amountMb) {
    }

    /**
     * Callback invoked when a {@code consume_items=true} item task consumes items from a player.
     */
    @FunctionalInterface
    public interface ItemConsumer {
        /**
         * Attempts to consume up to {@code needed} matching items and returns how many were actually consumed.
         */
        long consume(QuestTask.ItemTask task, long needed);
    }

    /**
     * Resolved reward payout produced when a player claims a quest reward.
     */
    public sealed interface GrantedReward permits GrantedReward.Items, GrantedReward.Xp {
        record Items(String itemId, int count, Map<String, Object> components) implements GrantedReward {
        }

        record Xp(int xpPoints, int xpLevels) implements GrantedReward {
        }
    }

    public record ClaimResult(boolean success, String message, List<GrantedReward> grants) {
        public static ClaimResult ok(List<GrantedReward> grants) {
            return new ClaimResult(true, "Claimed", List.copyOf(grants));
        }

        public static ClaimResult fail(String message) {
            return new ClaimResult(false, message, List.of());
        }
    }

    private volatile QuestBook book;
    private volatile DependencyGraph graph;
    private final TeamRegistry teamRegistry;
    private final Map<UUID, TeamQuestProgress> progressByTeam = new LinkedHashMap<>();
    private final List<Consumer<ProgressDelta>> deltaListeners = new CopyOnWriteArrayList<>();
    private final Random random;

    // Fast type-indexed task lists to avoid scanning unrelated tasks on events
    private volatile List<QuestTask.ItemTask> itemTasks = List.of();
    private volatile List<QuestTask.FluidTask> fluidTasks = List.of();
    private volatile Map<String, List<QuestTask.AdvancementTask>> advancementTasksById = Map.of();
    private volatile Map<String, List<QuestTask.DimensionTask>> dimensionTasksById = Map.of();
    private volatile Map<String, List<QuestTask.CustomTask>> customTasksByKey = Map.of();

    public QuestProgressEngine(QuestBook book, TeamRegistry teamRegistry) {
        this(book, teamRegistry, new Random());
    }

    public QuestProgressEngine(QuestBook book, TeamRegistry teamRegistry, Random random) {
        this.teamRegistry = Objects.requireNonNull(teamRegistry, "teamRegistry");
        this.random = Objects.requireNonNull(random, "random");
        reloadBook(Objects.requireNonNull(book, "book"));

        // Automatically merge solo progress into a newly created/joined party
        this.teamRegistry.addDeltaListener(this::onTeamDelta);
    }

    public synchronized void reloadBook(QuestBook newBook) {
        this.book = Objects.requireNonNull(newBook, "newBook");
        this.graph = new DependencyGraph(newBook);

        List<QuestTask.ItemTask> items = new ArrayList<>();
        List<QuestTask.FluidTask> fluids = new ArrayList<>();
        Map<String, List<QuestTask.AdvancementTask>> advs = new LinkedHashMap<>();
        Map<String, List<QuestTask.DimensionTask>> dims = new LinkedHashMap<>();
        Map<String, List<QuestTask.CustomTask>> customs = new LinkedHashMap<>();

        for (QuestTask task : newBook.tasksById().values()) {
            switch (task) {
                case QuestTask.ItemTask it -> items.add(it);
                case QuestTask.FluidTask ft -> fluids.add(ft);
                case QuestTask.AdvancementTask at -> advs.computeIfAbsent(at.advancementId(), k -> new ArrayList<>()).add(at);
                case QuestTask.DimensionTask dt -> dims.computeIfAbsent(dt.dimensionId(), k -> new ArrayList<>()).add(dt);
                case QuestTask.CustomTask ct -> customs.computeIfAbsent(ct.customKey(), k -> new ArrayList<>()).add(ct);
                case QuestTask.CheckmarkTask ignored -> {
                }
            }
        }
        this.itemTasks = List.copyOf(items);
        this.fluidTasks = List.copyOf(fluids);
        this.advancementTasksById = immutableListMap(advs);
        this.dimensionTasksById = immutableListMap(dims);
        this.customTasksByKey = immutableListMap(customs);
    }

    public QuestBook book() {
        return book;
    }

    public DependencyGraph graph() {
        return graph;
    }

    public TeamRegistry teamRegistry() {
        return teamRegistry;
    }

    public void addDeltaListener(Consumer<ProgressDelta> listener) {
        deltaListeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeDeltaListener(Consumer<ProgressDelta> listener) {
        deltaListeners.remove(listener);
    }

    private void emit(ProgressDelta delta) {
        for (Consumer<ProgressDelta> listener : deltaListeners) {
            listener.accept(delta);
        }
    }

    private void onTeamDelta(TeamDelta delta) {
        if (delta.kind() == TeamDelta.Kind.PLAYER_MOVED
                && delta.oldTeamId() != null
                && delta.newTeamId() != null
                && !delta.oldTeamId().equals(delta.newTeamId())) {
            // When moving from a solo team into a party, merge the player's solo progress into the party
            boolean movingIntoParty = teamRegistry.getTeam(delta.newTeamId())
                    .map(t -> t.isParty())
                    .orElse(false);
            if (movingIntoParty) {
                synchronized (this) {
                    TeamQuestProgress oldProg = progressByTeam.get(delta.oldTeamId());
                    if (oldProg != null) {
                        TeamQuestProgress newProg = getOrCreateProgress(delta.newTeamId());
                        newProg.mergeFrom(oldProg);
                        emit(fullSnapshotDelta(delta.newTeamId()));
                    }
                }
            }
        }
    }

    public synchronized TeamQuestProgress getOrCreateProgress(UUID teamId) {
        return progressByTeam.computeIfAbsent(teamId, TeamQuestProgress::new);
    }

    public synchronized TeamQuestProgress getProgressForPlayer(UUID playerId) {
        return getOrCreateProgress(teamRegistry.getTeamIdOrSelf(playerId));
    }

    public synchronized Map<UUID, TeamQuestProgress> allTeamProgress() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(progressByTeam));
    }

    public synchronized void loadProgress(Collection<TeamQuestProgress> loaded) {
        progressByTeam.clear();
        for (TeamQuestProgress p : loaded) {
            progressByTeam.put(p.teamId(), p);
        }
    }

    public synchronized ProgressDelta fullSnapshotDelta(UUID teamId) {
        TeamQuestProgress prog = getOrCreateProgress(teamId);
        return new ProgressDelta(
                ProgressDelta.Kind.FULL_SNAPSHOT,
                teamId,
                Map.copyOf(prog.allTaskProgress()),
                Map.copyOf(prog.allCompletedQuests()),
                List.of(),
                null,
                Set.of(),
                true
        );
    }

    /**
     * Evaluates item tasks against a player's inventory snapshot.
     * Supports both non-consuming detection tasks and {@code consume_items=true} tasks.
     */
    public synchronized boolean evaluateInventory(
            UUID playerId,
            List<InventoryItemView> inventory,
            @Nullable ItemConsumer itemConsumer
    ) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        for (QuestTask.ItemTask task : itemTasks) {
            if (progress.getTaskProgress(task.id()) >= task.maxProgress()) {
                continue;
            }
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            if (owner == null || !isTaskStartable(owner, progress)) {
                continue;
            }

            long matchedCount = 0L;
            for (InventoryItemView slot : inventory) {
                if (slot.count() > 0 && task.matcher().matches(slot.itemId(), slot.tags(), slot.components())) {
                    matchedCount += slot.count();
                }
            }
            if (matchedCount <= 0L) {
                continue;
            }

            long current = progress.getTaskProgress(task.id());
            long target = task.maxProgress();
            long next;
            if (task.consumeItems()) {
                long needed = target - current;
                long consumed = itemConsumer != null ? Math.min(needed, itemConsumer.consume(task, needed)) : 0L;
                if (consumed <= 0L) {
                    continue;
                }
                next = Math.min(target, current + consumed);
            } else {
                next = Math.min(target, Math.max(current, matchedCount));
            }

            if (progress.setTaskProgress(task.id(), next)) {
                taskUpdates.put(task.id(), next);
                checkQuestCompletion(owner, progress, newlyCompleted, toasts);
            }
        }

        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    /**
     * Evaluates fluid tasks against carried fluid containers (buckets/cells/drums/tanks).
     */
    public synchronized boolean evaluateFluids(UUID playerId, List<FluidContainerView> containers) {
        if (containers.isEmpty()) {
            return false;
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        Map<String, Long> totalsByFluid = new LinkedHashMap<>();
        for (FluidContainerView c : containers) {
            if (c.amountMb() > 0L) {
                totalsByFluid.merge(c.fluidId(), c.amountMb(), Long::sum);
            }
        }

        for (QuestTask.FluidTask task : fluidTasks) {
            if (progress.getTaskProgress(task.id()) >= task.maxProgress()) {
                continue;
            }
            Long held = totalsByFluid.get(task.fluidId());
            if (held == null || held <= 0L) {
                continue;
            }
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            if (owner == null || !isTaskStartable(owner, progress)) {
                continue;
            }
            long next = Math.min(task.maxProgress(), Math.max(progress.getTaskProgress(task.id()), held));
            if (progress.setTaskProgress(task.id(), next)) {
                taskUpdates.put(task.id(), next);
                checkQuestCompletion(owner, progress, newlyCompleted, toasts);
            }
        }

        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    /**
     * Completes a checkmark task clicked by a player.
     */
    public synchronized boolean completeCheckmark(UUID playerId, String taskId) {
        QuestTask task = book.task(taskId);
        if (!(task instanceof QuestTask.CheckmarkTask)) {
            return false;
        }
        QuestDefinition owner = book.ownerQuestForTask(taskId);
        if (owner == null) {
            return false;
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        if (!isTaskStartable(owner, progress)) {
            return false;
        }
        return setTaskProgressInternal(owner, task, progress, 1L);
    }

    /**
     * Evaluates advancement tasks when a player earns an advancement or criterion.
     */
    public synchronized boolean onAdvancementEarned(
            UUID playerId,
            String advancementId,
            @Nullable String criterionName
    ) {
        List<QuestTask.AdvancementTask> matching = advancementTasksById.get(advancementId);
        if (matching == null || matching.isEmpty()) {
            return false;
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        for (QuestTask.AdvancementTask task : matching) {
            if (progress.getTaskProgress(task.id()) >= 1L) {
                continue;
            }
            if (task.criterion() != null && !task.criterion().isEmpty()
                    && !task.criterion().equals(criterionName)) {
                continue;
            }
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            if (owner == null || !isTaskStartable(owner, progress)) {
                continue;
            }
            if (progress.setTaskProgress(task.id(), 1L)) {
                taskUpdates.put(task.id(), 1L);
                checkQuestCompletion(owner, progress, newlyCompleted, toasts);
            }
        }
        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    /**
     * Evaluates dimension tasks when a player enters a dimension (e.g., {@code ashfall:asteroid_field}).
     */
    public synchronized boolean onDimensionEntered(UUID playerId, String dimensionId) {
        List<QuestTask.DimensionTask> matching = dimensionTasksById.get(dimensionId);
        if (matching == null || matching.isEmpty()) {
            return false;
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        for (QuestTask.DimensionTask task : matching) {
            if (progress.getTaskProgress(task.id()) >= 1L) {
                continue;
            }
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            if (owner == null || !isTaskStartable(owner, progress)) {
                continue;
            }
            if (progress.setTaskProgress(task.id(), 1L)) {
                taskUpdates.put(task.id(), 1L);
                checkQuestCompletion(owner, progress, newlyCompleted, toasts);
            }
        }
        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    /**
     * Advances a custom task by exact task ID or custom key (invoked by {@code CustomQuestTaskEvent} handlers).
     */
    public synchronized boolean advanceCustomTask(UUID playerId, String taskIdOrKey, long amount) {
        if (amount <= 0L) {
            return false;
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        List<QuestTask.CustomTask> candidates = new ArrayList<>();
        QuestTask byId = book.task(taskIdOrKey);
        if (byId instanceof QuestTask.CustomTask ct) {
            candidates.add(ct);
        } else {
            List<QuestTask.CustomTask> byKey = customTasksByKey.get(taskIdOrKey);
            if (byKey != null) {
                candidates.addAll(byKey);
            }
        }

        for (QuestTask.CustomTask task : candidates) {
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            if (owner == null || !isTaskStartable(owner, progress)) {
                continue;
            }
            long next = Math.min(task.maxProgress(), progress.getTaskProgress(task.id()) + amount);
            if (progress.setTaskProgress(task.id(), next)) {
                taskUpdates.put(task.id(), next);
                checkQuestCompletion(owner, progress, newlyCompleted, toasts);
            }
        }
        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    /**
     * Claims a single reward for {@code playerId}.
     * Enforces quest completion and per-player (or team) claim uniqueness.
     */
    public synchronized ClaimResult claimReward(UUID playerId, String rewardId) {
        QuestReward reward = book.reward(rewardId);
        if (reward == null) {
            return ClaimResult.fail("Unknown reward: " + rewardId);
        }
        QuestDefinition owner = book.ownerQuestForReward(rewardId);
        if (owner == null) {
            return ClaimResult.fail("Reward has no owning quest.");
        }
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        if (!progress.isQuestCompleted(owner.id())) {
            return ClaimResult.fail("Quest is not completed yet.");
        }
        if (progress.isRewardClaimed(playerId, rewardId, reward.teamReward())) {
            return ClaimResult.fail("Reward already claimed.");
        }

        List<GrantedReward> grants = resolveRewardGrants(reward);
        progress.markRewardClaimed(playerId, rewardId, reward.teamReward());

        emit(new ProgressDelta(
                ProgressDelta.Kind.REWARD_CLAIMED,
                progress.teamId(),
                Map.of(),
                Map.of(),
                List.of(),
                playerId,
                Set.of(rewardId),
                false
        ));

        // If quest is repeatable and all its rewards are now claimed by this player, allow repeat
        if (owner.canRepeat() && allRewardsClaimedBy(owner, playerId, progress)) {
            resetRepeatableQuest(owner, progress);
        }
        return ClaimResult.ok(grants);
    }

    /**
     * Claims all eligible unclaimed rewards across completed quests, skipping rewards with
     * {@code excludeFromClaimAll == true}.
     */
    public synchronized ClaimResult claimAllRewards(UUID playerId) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        List<GrantedReward> allGrants = new ArrayList<>();
        Set<String> claimedIds = new LinkedHashSet<>();

        for (String questId : new ArrayList<>(progress.allCompletedQuests().keySet())) {
            QuestDefinition quest = book.quest(questId);
            if (quest == null) {
                continue;
            }
            for (QuestReward reward : quest.rewards()) {
                if (reward.excludeFromClaimAll()) {
                    continue;
                }
                if (progress.isRewardClaimed(playerId, reward.id(), reward.teamReward())) {
                    continue;
                }
                allGrants.addAll(resolveRewardGrants(reward));
                progress.markRewardClaimed(playerId, reward.id(), reward.teamReward());
                claimedIds.add(reward.id());
            }
        }

        if (claimedIds.isEmpty()) {
            return ClaimResult.fail("No claimable rewards available.");
        }
        emit(new ProgressDelta(
                ProgressDelta.Kind.REWARD_CLAIMED,
                progress.teamId(),
                Map.of(),
                Map.of(),
                List.of(),
                playerId,
                Collections.unmodifiableSet(claimedIds),
                false
        ));
        return ClaimResult.ok(allGrants);
    }

    /**
     * Counts how many unclaimed rewards a player currently has across all completed quests.
     */
    public synchronized int countUnclaimedRewards(UUID playerId) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        int count = 0;
        for (String questId : progress.allCompletedQuests().keySet()) {
            QuestDefinition quest = book.quest(questId);
            if (quest == null) {
                continue;
            }
            for (QuestReward r : quest.rewards()) {
                if (!progress.isRewardClaimed(playerId, r.id(), r.teamReward())) {
                    count++;
                }
            }
        }
        return count;
    }

    private List<GrantedReward> resolveRewardGrants(QuestReward reward) {
        return switch (reward) {
            case QuestReward.ItemReward ir -> {
                int qty = ir.randomBonus() > 0 ? ir.count() + random.nextInt(ir.randomBonus() + 1) : ir.count();
                yield List.of(new GrantedReward.Items(ir.itemId(), qty, ir.components()));
            }
            case QuestReward.XpReward xr -> List.of(new GrantedReward.Xp(xr.xp(), xr.xpLevels()));
            case QuestReward.LootReward lr -> rollTable(lr.tableId(), true);
            case QuestReward.RandomReward rr -> rollTable(rr.tableId(), false);
        };
    }

    private List<GrantedReward> rollTable(String tableId, boolean fullLootSize) {
        RewardTable table = book.rewardTable(tableId);
        if (table == null || table.entries().isEmpty()) {
            return List.of();
        }
        List<RewardTable.Entry> picked = fullLootSize ? table.rollLoot(random) : table.rollSingle(random);
        List<GrantedReward> grants = new ArrayList<>(picked.size());
        for (RewardTable.Entry e : picked) {
            grants.add(new GrantedReward.Items(e.itemId(), e.rollCount(random), e.components()));
        }
        return grants;
    }

    private boolean isTaskStartable(QuestDefinition quest, TeamQuestProgress progress) {
        if (progress.isQuestCompleted(quest.id())) {
            return false;
        }
        // Check chapter/quest progression mode: "flexible" allows task progress before dependencies complete,
        // while "linear" requires dependencies to be met before progress accumulates.
        String mode = quest.progressionMode();
        if (mode == null) {
            var ch = book.ownerChapter(quest.id());
            mode = ch != null ? ch.progressionMode() : book.progressionMode();
        }
        if ("flexible".equalsIgnoreCase(mode)) {
            return true;
        }
        return graph.areDependenciesMet(quest, progress);
    }

    private boolean setTaskProgressInternal(
            QuestDefinition owner,
            QuestTask task,
            TeamQuestProgress progress,
            long value
    ) {
        Map<String, Long> taskUpdates = new LinkedHashMap<>();
        Map<String, Long> newlyCompleted = new LinkedHashMap<>();
        List<String> toasts = new ArrayList<>();

        long clamped = Math.min(task.maxProgress(), Math.max(0L, value));
        if (progress.setTaskProgress(task.id(), clamped)) {
            taskUpdates.put(task.id(), clamped);
            checkQuestCompletion(owner, progress, newlyCompleted, toasts);
        }
        return emitIfChanged(progress.teamId(), taskUpdates, newlyCompleted, toasts);
    }

    private void checkQuestCompletion(
            QuestDefinition quest,
            TeamQuestProgress progress,
            Map<String, Long> newlyCompleted,
            List<String> toasts
    ) {
        if (progress.isQuestCompleted(quest.id())) {
            return;
        }
        if (!graph.areDependenciesMet(quest, progress)) {
            return;
        }
        if (!graph.areRequiredTasksCompleted(quest, progress)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (progress.markQuestCompleted(quest.id(), now)) {
            newlyCompleted.put(quest.id(), now);
            if (!quest.disableToast()) {
                toasts.add(quest.id());
            }
            // Cascade: in flexible mode, downstream quests may already have their tasks filled and now unlock!
            for (String depQuestId : graph.directDependents(quest.id())) {
                QuestDefinition downstream = book.quest(depQuestId);
                if (downstream != null) {
                    checkQuestCompletion(downstream, progress, newlyCompleted, toasts);
                }
            }
        }
    }

    private boolean emitIfChanged(
            UUID teamId,
            Map<String, Long> taskUpdates,
            Map<String, Long> newlyCompleted,
            List<String> toasts
    ) {
        if (taskUpdates.isEmpty() && newlyCompleted.isEmpty()) {
            return false;
        }
        ProgressDelta.Kind kind = newlyCompleted.isEmpty()
                ? ProgressDelta.Kind.TASK_UPDATE
                : ProgressDelta.Kind.QUEST_COMPLETED;
        emit(new ProgressDelta(
                kind,
                teamId,
                Collections.unmodifiableMap(taskUpdates),
                Collections.unmodifiableMap(newlyCompleted),
                List.copyOf(toasts),
                null,
                Set.of(),
                false
        ));
        return true;
    }

    private boolean allRewardsClaimedBy(QuestDefinition quest, UUID playerId, TeamQuestProgress progress) {
        for (QuestReward r : quest.rewards()) {
            if (!progress.isRewardClaimed(playerId, r.id(), r.teamReward())) {
                return false;
            }
        }
        return true;
    }

    private void resetRepeatableQuest(QuestDefinition quest, TeamQuestProgress progress) {
        List<String> tids = quest.tasks().stream().map(QuestTask::id).toList();
        List<String> rids = quest.rewards().stream().map(QuestReward::id).toList();
        progress.resetQuestForRepeat(quest.id(), tids, rids);
        emit(fullSnapshotDelta(progress.teamId()));
    }

    private static <T> Map<String, List<T>> immutableListMap(Map<String, List<T>> src) {
        Map<String, List<T>> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<T>> e : src.entrySet()) {
            out.put(e.getKey(), List.copyOf(e.getValue()));
        }
        return Collections.unmodifiableMap(out);
    }
}
