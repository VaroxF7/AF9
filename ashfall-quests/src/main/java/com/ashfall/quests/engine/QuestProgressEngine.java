package com.ashfall.quests.engine;

import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.RewardOptions;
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
import java.util.function.Function;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;

/**
 * Progress of all teams: what a task, a completed quest or a claimed reward changes, and what follows from it.
 * It knows nothing about the running game; the server runtime tells it what players did and hands out what it grants.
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

    /** What a player receives for a claimed reward. */
    public sealed interface GrantedReward
            permits GrantedReward.Items, GrantedReward.Xp, GrantedReward.Action {

        /** @param onlyOne skipped if the player already has the item */
        record Items(String itemId, int count, Map<String, Object> components, boolean onlyOne)
                implements GrantedReward {
            public Items(String itemId, int count, Map<String, Object> components) {
                this(itemId, count, components, false);
            }
        }

        record Xp(int xpPoints, int xpLevels) implements GrantedReward {
        }

        /** Something done to the player, such as running a command. */
        record Action(QuestReward.ActionReward reward, QuestDefinition quest) implements GrantedReward {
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

    /** Reward tables can contain rewards that draw from reward tables. */
    private static final int MAX_TABLE_DEPTH = 8;

    private volatile QuestBook book;
    private volatile DependencyGraph graph;
    private final TeamRegistry teamRegistry;
    private final Map<UUID, TeamQuestProgress> progressByTeam = new LinkedHashMap<>();
    private final List<Consumer<ProgressDelta>> deltaListeners = new CopyOnWriteArrayList<>();
    private final Random random;
    private volatile List<QuestDefinition> questsWithoutTasks = List.of();
    private volatile Predicate<String> itemExists = itemId -> true;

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

    /** Sets how to find out whether the game has an item; rewards that are missing cannot be claimed. */
    public void setItemExists(Predicate<String> itemExists) {
        this.itemExists = Objects.requireNonNull(itemExists, "itemExists");
    }

    public synchronized void reloadBook(QuestBook newBook) {
        this.book = Objects.requireNonNull(newBook, "newBook");
        this.graph = new DependencyGraph(newBook);
        this.questsWithoutTasks = newBook.questsById().values().stream().filter(q -> q.tasks().isEmpty()).toList();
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

    // ------------------------------------------------------------- task progress

    /** The changes of one step, sent out together at the end of it. */
    private final class Changes {
        final TeamQuestProgress progress;
        final Map<String, Long> tasks = new LinkedHashMap<>();
        final Map<String, Long> quests = new LinkedHashMap<>();
        final List<String> toasts = new ArrayList<>();

        Changes(TeamQuestProgress progress) {
            this.progress = progress;
        }

        void set(QuestTask task, long value) {
            long clamped = Math.clamp(value, 0L, task.maxProgress());
            if (!progress.setTaskProgress(task.id(), clamped)) {
                return;
            }
            tasks.put(task.id(), clamped);
            QuestDefinition owner = book.ownerQuestForTask(task.id());
            complete(owner);
            if (clamped >= task.maxProgress() && !task.disableToast()
                    && owner.tasks().size() > 1 && !quests.containsKey(owner.id())) {
                toasts.add(task.id());
            }
            // Other quests can depend on a single task, or on this quest having been started.
            completeDependents(owner.id());
        }

        /** Completes the quest if nothing is missing any more, and then the quests that only waited for it. */
        void complete(QuestDefinition quest) {
            if (progress.isQuestCompleted(quest.id())
                    || progress.cooldownUntil(quest.id()) > System.currentTimeMillis()
                    || !graph.areRequiredTasksCompleted(quest, progress)
                    || !graph.areDependenciesMet(quest, progress)
                    || graph.isExcluded(quest, progress)) {
                return;
            }
            long now = System.currentTimeMillis();
            progress.markQuestCompleted(quest.id(), now);
            progress.setCooldownUntil(quest.id(), 0L);
            quests.put(quest.id(), now);
            if (!quest.disableToast()) {
                toasts.add(quest.id());
            }
            completeDependents(quest.id());

            ChapterDefinition chapter = book.ownerChapter(quest.id());
            if (!quest.optional() && graph.isChapterCompleted(chapter, progress)) {
                if (!chapter.disableToast() && !chapter.alwaysInvisible() && !toasts.contains(chapter.id())) {
                    toasts.add(chapter.id());
                }
                completeDependents(chapter.id());
            }
        }

        private void completeDependents(String id) {
            for (String dependent : graph.directDependents(id)) {
                complete(book.quest(dependent));
            }
        }

        boolean send() {
            if (tasks.isEmpty() && quests.isEmpty()) {
                return false;
            }
            emit(new ProgressDelta(
                    quests.isEmpty() ? ProgressDelta.Kind.TASK_UPDATE : ProgressDelta.Kind.QUEST_COMPLETED,
                    progress.teamId(),
                    Collections.unmodifiableMap(tasks),
                    Collections.unmodifiableMap(quests),
                    List.copyOf(toasts),
                    null,
                    Set.of(),
                    false
            ));
            return true;
        }
    }

    /** Returns true if the task is unfinished and may make progress now. */
    public synchronized boolean isOpen(QuestTask task, UUID playerId) {
        return isOpen(task, getProgressForPlayer(playerId));
    }

    private boolean isOpen(QuestTask task, TeamQuestProgress progress) {
        if (progress.getTaskProgress(task.id()) >= task.maxProgress()) {
            return false;
        }
        QuestDefinition owner = book.ownerQuestForTask(task.id());
        return owner != null
                && progress.cooldownUntil(owner.id()) <= System.currentTimeMillis()
                && graph.canStart(task, owner, progress);
    }

    /** All tasks of a type that are open for the player's team. */
    public synchronized <T extends QuestTask> List<T> openTasks(UUID playerId, Class<T> type) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        List<T> out = new ArrayList<>();
        for (QuestTask task : book.tasksById().values()) {
            if (type.isInstance(task) && isOpen(task, progress)) {
                out.add(type.cast(task));
            }
        }
        return out;
    }

    /** Raises a task to {@code value} if it is open; progress never goes back. */
    public synchronized boolean raiseProgress(UUID playerId, QuestTask task, long value) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        if (!isOpen(task, progress) || value <= progress.getTaskProgress(task.id())) {
            return false;
        }
        Changes changes = new Changes(progress);
        changes.set(task, value);
        return changes.send();
    }

    /** Adds to a task if it is open. */
    public synchronized boolean addProgress(UUID playerId, QuestTask task, long amount) {
        return amount > 0L
                && raiseProgress(playerId, task, getProgressForPlayer(playerId).getTaskProgress(task.id()) + amount);
    }

    /**
     * Hands something in for a task that takes items, fluid, energy or experience away.
     *
     * @param taker is asked for the missing amount, takes up to that much from the player and returns how much it took
     */
    public synchronized boolean submit(UUID playerId, QuestTask task, LongUnaryOperator taker) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        if (!isOpen(task, progress)) {
            return false;
        }
        long missing = task.maxProgress() - progress.getTaskProgress(task.id());
        return addProgress(playerId, task, Math.min(missing, taker.applyAsLong(missing)));
    }

    /** Completes quests that have nothing to do and only waited for the quests before them. */
    public synchronized boolean completeQuestsWithoutTasks(UUID playerId) {
        Changes changes = new Changes(getProgressForPlayer(playerId));
        questsWithoutTasks.forEach(changes::complete);
        return changes.send();
    }

    /**
     * Checks the item tasks that only look at what the player carries. Tasks that take the items away are handed in
     * with {@link #submit}, tasks that count crafted items with {@link #onItemCrafted}.
     */
    public synchronized boolean evaluateInventory(UUID playerId, List<InventoryItemView> inventory) {
        Changes changes = new Changes(getProgressForPlayer(playerId));
        for (QuestTask.ItemTask task : openTasks(playerId, QuestTask.ItemTask.class)) {
            if (task.consumeItems() || task.onlyFromCrafting() || task.taskScreenOnly()) {
                continue;
            }
            long matched = 0L;
            for (InventoryItemView slot : inventory) {
                if (slot.count() > 0 && task.matcher().matches(slot.itemId(), slot.tags(), slot.components())) {
                    matched += slot.count();
                }
            }
            // An earlier task of this round can have completed the quest.
            if (matched > changes.progress.getTaskProgress(task.id()) && isOpen(task, changes.progress)) {
                changes.set(task, matched);
            }
        }
        return changes.send();
    }

    public synchronized boolean onItemCrafted(UUID playerId, InventoryItemView crafted) {
        boolean changed = false;
        for (QuestTask.ItemTask task : openTasks(playerId, QuestTask.ItemTask.class)) {
            if (task.onlyFromCrafting()
                    && task.matcher().matches(crafted.itemId(), crafted.tags(), crafted.components())) {
                changed |= addProgress(playerId, task, crafted.count());
            }
        }
        return changed;
    }

    /**
     * Completes a checkmark task clicked by a player.
     */
    public synchronized boolean completeCheckmark(UUID playerId, String taskId) {
        return book.task(taskId) instanceof QuestTask.CheckmarkTask task && raiseProgress(playerId, task, 1L);
    }

    /**
     * Completes the tasks for an advancement the player has.
     *
     * @param criterionName the part of the advancement that was reached, or null if it is complete
     */
    public synchronized boolean onAdvancementEarned(UUID playerId, String advancementId,
                                                    @Nullable String criterionName) {
        boolean changed = false;
        for (QuestTask.AdvancementTask task : openTasks(playerId, QuestTask.AdvancementTask.class)) {
            boolean whole = task.criterion() == null || task.criterion().isEmpty();
            if (task.advancementId().equals(advancementId)
                    && (criterionName == null || !whole && task.criterion().equals(criterionName))) {
                changed |= raiseProgress(playerId, task, 1L);
            }
        }
        return changed;
    }

    /**
     * Evaluates dimension tasks for the dimension the player is in (e.g., {@code ashfall:asteroid_field}).
     */
    public synchronized boolean onDimensionEntered(UUID playerId, String dimensionId) {
        boolean changed = false;
        for (QuestTask.DimensionTask task : openTasks(playerId, QuestTask.DimensionTask.class)) {
            if (task.dimensionId().equals(dimensionId)) {
                changed |= raiseProgress(playerId, task, 1L);
            }
        }
        return changed;
    }

    /**
     * Advances a custom task by exact task ID or custom key (invoked by {@code CustomQuestTaskEvent} handlers).
     */
    public synchronized boolean advanceCustomTask(UUID playerId, String taskIdOrKey, long amount) {
        if (book.task(taskIdOrKey) instanceof QuestTask.CustomTask task) {
            return addProgress(playerId, task, amount);
        }
        boolean changed = false;
        for (QuestTask.CustomTask task : openTasks(playerId, QuestTask.CustomTask.class)) {
            if (task.customKey().equals(taskIdOrKey)) {
                changed |= addProgress(playerId, task, amount);
            }
        }
        return changed;
    }

    /**
     * Completes or resets a part of the book for the player's team, whatever the dependencies say.
     *
     * @param target the id of a chapter, quest, quest link, task or reward, '#' and a tag, or "*" for everything
     * @return number of quests and tasks that were addressed; 0 if there is no such target
     */
    public synchronized int changeProgress(UUID playerId, String target, boolean complete) {
        List<String> ids = target.equals("*") || target.equals("1")
                ? book.chapters().stream().map(ChapterDefinition::id).toList()
                : target.startsWith("#") ? book.idsWithTag(target.substring(1))
                : List.of(target.toUpperCase(java.util.Locale.ROOT));
        Changes changes = new Changes(getProgressForPlayer(playerId));
        int found = 0;
        for (String id : ids) {
            QuestTask task = book.task(id);
            ChapterDefinition chapter = book.chapterById(id).orElse(null);
            if (chapter != null) {
                chapter.quests().forEach(quest -> force(quest, complete, changes));
                found += chapter.quests().size();
            } else if (task != null) {
                if (complete) {
                    changes.set(task, task.maxProgress());
                } else {
                    changes.progress.setTaskProgress(id, 0L);
                    changes.progress.unmarkQuestCompleted(book.ownerQuestForTask(id).id());
                }
                found++;
            } else if (book.resolveDependencyToQuest(id) != null) {
                force(book.resolveDependencyToQuest(id), complete, changes);
                found++;
            } else if (book.reward(id) != null) {
                if (!complete) {
                    changes.progress.unclaimReward(id);
                }
                found++;
            }
        }
        if (complete) {
            changes.send();
        } else if (found > 0) {
            emit(fullSnapshotDelta(changes.progress.teamId()));
        }
        return found;
    }

    private void force(QuestDefinition quest, boolean complete, Changes changes) {
        if (!complete) {
            reset(quest, changes.progress);
            return;
        }
        for (QuestTask task : quest.tasks()) {
            changes.set(task, task.maxProgress());
        }
        long now = System.currentTimeMillis();
        if (changes.progress.markQuestCompleted(quest.id(), now)) {
            changes.quests.put(quest.id(), now);
            if (!quest.disableToast()) {
                changes.toasts.add(quest.id());
            }
            changes.completeDependents(quest.id());
        }
    }

    // ------------------------------------------------------------------- rewards

    /** Blocks or frees the rewards of the player's team. */
    public synchronized void setRewardsBlocked(UUID playerId, boolean blocked) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        progress.setRewardsBlocked(blocked);
        emit(fullSnapshotDelta(progress.teamId()));
    }

    /** Returns true if the team's rewards are blocked and this one is no exception. */
    public synchronized boolean isBlocked(QuestReward reward, TeamQuestProgress progress) {
        QuestDefinition owner = book.ownerQuestForReward(reward.id());
        return progress.rewardsBlocked()
                && !book.rewardOptions(reward.id()).ignoreRewardBlocking()
                && !(owner != null && owner.extras().ignoreRewardBlocking());
    }

    public ClaimResult claimReward(UUID playerId, String rewardId) {
        return claimReward(playerId, rewardId, -1);
    }

    /**
     * Claims a single reward for {@code playerId}.
     *
     * @param choice which entry of the table the player picked, for a choice reward
     */
    public synchronized ClaimResult claimReward(UUID playerId, String rewardId, int choice) {
        QuestReward reward = book.reward(rewardId);
        if (reward == null) {
            return ClaimResult.fail("Unknown reward: " + rewardId);
        }
        QuestDefinition owner = book.ownerQuestForReward(rewardId);
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        if (!progress.isQuestCompleted(owner.id())) {
            return ClaimResult.fail("Quest is not completed yet.");
        }
        if (progress.isRewardClaimed(playerId, rewardId, reward.teamReward())) {
            return ClaimResult.fail("Reward already claimed.");
        }
        if (isBlocked(reward, progress)) {
            return ClaimResult.fail("Rewards are blocked for this team.");
        }
        if (!canGive(book, reward, itemExists)) {
            return ClaimResult.fail("The mod of this reward is missing.");
        }
        List<GrantedReward> grants;
        if (reward instanceof QuestReward.ChoiceReward choiceReward) {
            RewardTable table = book.rewardTable(choiceReward.tableId());
            if (table == null || choice < 0 || choice >= table.entries().size()) {
                return ClaimResult.fail("Choose one of the rewards.");
            }
            if (!canGive(book, table.entries().get(choice), itemExists, 0)) {
                return ClaimResult.fail("The mod of this reward is missing.");
            }
            grants = grantsOf(table.entries().get(choice), owner, 0);
        } else {
            grants = grantsOf(reward, owner, 0);
        }
        markClaimed(playerId, progress, List.of(reward));
        return ClaimResult.ok(grants);
    }

    /**
     * Claims all eligible unclaimed rewards across completed quests, skipping rewards with
     * {@code excludeFromClaimAll == true}.
     */
    public synchronized ClaimResult claimAllRewards(UUID playerId) {
        ClaimResult result = claimMany(playerId, getProgressForPlayer(playerId).allCompletedQuests().keySet(),
                reward -> !reward.excludeFromClaimAll() && !(reward instanceof QuestReward.ChoiceReward));
        return result.success() ? result : ClaimResult.fail("No claimable rewards available.");
    }

    /**
     * Claims the rewards of completed quests that are claimed without a click.
     *
     * @param mode which of them
     */
    public synchronized ClaimResult claimAutomatic(UUID playerId, Collection<String> questIds,
                                                   RewardOptions.AutoClaim mode) {
        return claimMany(playerId, questIds, reward -> book.rewardOptions(reward.id()).autoClaim() == mode);
    }

    private ClaimResult claimMany(UUID playerId, Collection<String> questIds, Predicate<QuestReward> filter) {
        TeamQuestProgress progress = getProgressForPlayer(playerId);
        List<GrantedReward> grants = new ArrayList<>();
        List<QuestReward> claimed = new ArrayList<>();
        for (String questId : questIds) {
            QuestDefinition quest = book.quest(questId);
            if (quest == null || !progress.isQuestCompleted(questId)) {
                continue;
            }
            for (QuestReward reward : quest.rewards()) {
                if (filter.test(reward) && !isBlocked(reward, progress) && canGive(book, reward, itemExists)
                        && !progress.isRewardClaimed(playerId, reward.id(), reward.teamReward())) {
                    grants.addAll(grantsOf(reward, quest, 0));
                    claimed.add(reward);
                }
            }
        }
        if (claimed.isEmpty()) {
            return ClaimResult.fail("Nothing to claim.");
        }
        markClaimed(playerId, progress, claimed);
        return ClaimResult.ok(grants);
    }

    /** Records the claims, tells the team and restarts repeatable quests whose rewards are all claimed now. */
    private void markClaimed(UUID playerId, TeamQuestProgress progress, List<QuestReward> rewards) {
        Set<String> ids = new LinkedHashSet<>();
        Set<QuestDefinition> quests = new LinkedHashSet<>();
        for (QuestReward reward : rewards) {
            progress.markRewardClaimed(playerId, reward.id(), reward.teamReward());
            ids.add(reward.id());
            quests.add(book.ownerQuestForReward(reward.id()));
        }
        emit(new ProgressDelta(
                ProgressDelta.Kind.REWARD_CLAIMED,
                progress.teamId(),
                Map.of(),
                Map.of(),
                List.of(),
                playerId,
                Collections.unmodifiableSet(ids),
                false
        ));
        boolean restarted = false;
        for (QuestDefinition quest : quests) {
            if (quest.canRepeat() && quest.rewards().stream()
                    .allMatch(r -> progress.isRewardClaimed(playerId, r.id(), r.teamReward())
                            || !canGive(book, r, itemExists))) {
                reset(quest, progress);
                int seconds = quest.extras().repeatCooldownSeconds();
                progress.setCooldownUntil(quest.id(),
                        seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0L);
                restarted = true;
            }
        }
        if (restarted) {
            emit(fullSnapshotDelta(progress.teamId()));
        }
    }

    private static void reset(QuestDefinition quest, TeamQuestProgress progress) {
        progress.resetQuestForRepeat(quest.id(),
                quest.tasks().stream().map(QuestTask::id).toList(),
                quest.rewards().stream().map(QuestReward::id).toList());
        progress.setCooldownUntil(quest.id(), 0L);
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

    /**
     * Returns false if there is nothing to get, because the items of the reward belong to mods that are not installed.
     * Such a reward stays unclaimed, so that it is still there once the mod is.
     */
    public static boolean canGive(QuestBook book, QuestReward reward, Predicate<String> itemExists) {
        return canGive(book, reward, itemExists, 0);
    }

    private static boolean canGive(QuestBook book, QuestReward reward, Predicate<String> itemExists, int depth) {
        String tableId = switch (reward) {
            case QuestReward.ItemReward item -> itemExists.test(item.itemId()) ? "" : null;
            case QuestReward.LootReward loot -> loot.tableId();
            case QuestReward.RandomReward one -> one.tableId();
            case QuestReward.AllTableReward all -> all.tableId();
            case QuestReward.ChoiceReward choice -> choice.tableId();
            case QuestReward.XpReward ignored -> "";
            case QuestReward.ActionReward ignored -> "";
        };
        if (tableId == null || tableId.isEmpty()) {
            return tableId != null;
        }
        RewardTable table = book.rewardTable(tableId);
        return table == null || depth >= MAX_TABLE_DEPTH || table.entries().isEmpty() || table.entries().stream()
                .anyMatch(entry -> canGive(book, entry, itemExists, depth + 1));
    }

    private static boolean canGive(QuestBook book, RewardTable.Entry entry, Predicate<String> itemExists, int depth) {
        return entry.reward() != null ? canGive(book, entry.reward(), itemExists, depth)
                : itemExists.test(entry.itemId());
    }

    private List<GrantedReward> grantsOf(QuestReward reward, QuestDefinition quest, int depth) {
        return switch (reward) {
            case QuestReward.ItemReward item -> {
                int count = item.count() + (item.randomBonus() > 0 ? random.nextInt(item.randomBonus() + 1) : 0);
                yield List.of(new GrantedReward.Items(item.itemId(), count, item.components(),
                        book.rewardOptions(item.id()).onlyOne()));
            }
            case QuestReward.XpReward xp -> List.of(new GrantedReward.Xp(xp.xp(), xp.xpLevels()));
            case QuestReward.LootReward loot -> draw(loot.tableId(), table -> table.rollLoot(random), quest, depth);
            case QuestReward.RandomReward one -> draw(one.tableId(), table -> table.rollSingle(random), quest, depth);
            case QuestReward.AllTableReward all -> draw(all.tableId(), RewardTable::entries, quest, depth);
            // Inside another table nobody can be asked, so it is drawn.
            case QuestReward.ChoiceReward choice ->
                    draw(choice.tableId(), table -> table.rollSingle(random), quest, depth);
            case QuestReward.ActionReward action -> List.of(new GrantedReward.Action(action, quest));
        };
    }

    private List<GrantedReward> draw(String tableId, Function<RewardTable, List<RewardTable.Entry>> drawer,
                                     QuestDefinition quest, int depth) {
        RewardTable table = book.rewardTable(tableId);
        if (table == null || depth >= MAX_TABLE_DEPTH) {
            return List.of();
        }
        List<GrantedReward> grants = new ArrayList<>();
        RewardTable available = table.withEntries(table.entries().stream()
                .filter(entry -> canGive(book, entry, itemExists, depth + 1)).toList());
        for (RewardTable.Entry entry : drawer.apply(available)) {
            grants.addAll(grantsOf(entry, quest, depth + 1));
        }
        return grants;
    }

    private List<GrantedReward> grantsOf(RewardTable.Entry entry, QuestDefinition quest, int depth) {
        return entry.reward() != null
                ? grantsOf(entry.reward(), quest, depth)
                : List.of(new GrantedReward.Items(entry.itemId(), entry.rollCount(random), entry.components()));
    }
}
