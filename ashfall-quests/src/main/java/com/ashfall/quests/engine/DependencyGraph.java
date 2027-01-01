package com.ashfall.quests.engine;

import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestExtras;
import com.ashfall.quests.model.QuestTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates which quests of a {@link QuestBook} are open, done and visible for a team.
 *
 * <p>A dependency is the id of a quest, a quest link (which stands for its quest), a task or a whole chapter.
 */
public final class DependencyGraph {

    private final QuestBook book;
    /** Quest or chapter id to the quests that depend on it, on one of its tasks or on a link to it. */
    private final Map<String, List<String>> dependentsById;
    private final boolean anyExclusion;

    public DependencyGraph(QuestBook book) {
        this.book = Objects.requireNonNull(book, "book");
        Map<String, Set<String>> rev = new LinkedHashMap<>();
        boolean exclusion = false;
        for (QuestDefinition q : book.questsById().values()) {
            exclusion |= q.extras().maxCompletableDependents() > 0;
            for (String depId : q.dependencies()) {
                QuestDefinition target = book.resolveDependencyToQuest(depId);
                String targetId = target != null ? target.id() : depId;
                if (!targetId.equals(q.id())) {
                    rev.computeIfAbsent(targetId, k -> new LinkedHashSet<>()).add(q.id());
                }
            }
        }
        this.anyExclusion = exclusion;
        Map<String, List<String>> immutable = new LinkedHashMap<>();
        rev.forEach((id, dependents) -> immutable.put(id, List.copyOf(dependents)));
        this.dependentsById = Collections.unmodifiableMap(immutable);
    }

    public QuestBook book() {
        return book;
    }

    public boolean isDependencySatisfied(String depId, TeamQuestProgress progress) {
        return isDependencySatisfied(depId, progress, false);
    }

    /** @param started true if it is enough that the dependency has been started */
    private boolean isDependencySatisfied(String depId, TeamQuestProgress progress, boolean started) {
        QuestTask task = book.task(depId);
        if (task != null) {
            long done = progress.getTaskProgress(task.id());
            return done >= task.maxProgress() || started && done > 0L
                    || progress.isQuestCompleted(book.ownerQuestForTask(depId).id());
        }
        QuestDefinition quest = book.resolveDependencyToQuest(depId);
        if (quest != null) {
            return progress.isQuestCompleted(quest.id()) || started && isStarted(quest, progress);
        }
        ChapterDefinition chapter = book.chapterById(depId).orElse(null);
        if (chapter != null) {
            return isChapterCompleted(chapter, progress)
                    || started && chapter.quests().stream()
                    .anyMatch(q -> progress.isQuestCompleted(q.id()) || isStarted(q, progress));
        }
        // An id that no longer exists must not lock the quest for ever.
        return true;
    }

    private static boolean isStarted(QuestDefinition quest, TeamQuestProgress progress) {
        return quest.tasks().stream().anyMatch(task -> progress.getTaskProgress(task.id()) > 0L);
    }

    /** A chapter is complete when all its quests are, apart from the optional ones. */
    public boolean isChapterCompleted(ChapterDefinition chapter, TeamQuestProgress progress) {
        boolean any = false;
        for (QuestDefinition quest : chapter.quests()) {
            if (!quest.optional()) {
                any = true;
                if (!progress.isQuestCompleted(quest.id())) {
                    return false;
                }
            }
        }
        return any;
    }

    /** Returns true if what the quest depends on is done, as far as the quest asks for it. */
    public boolean areDependenciesMet(QuestDefinition quest, TeamQuestProgress progress) {
        List<String> deps = quest.dependencies();
        if (deps.isEmpty()) {
            return true;
        }
        int minReq = Math.min(quest.minRequiredDependencies(), deps.size());
        if (minReq > 0) {
            return deps.stream().filter(dep -> isDependencySatisfied(dep, progress)).limit(minReq).count() == minReq;
        }
        QuestExtras.DependencyRequirement requirement = quest.extras().dependencyRequirement();
        boolean started = requirement.needsOnlyStarted();
        return requirement.needsOnlyOne()
                ? deps.stream().anyMatch(dep -> isDependencySatisfied(dep, progress, started))
                : deps.stream().allMatch(dep -> isDependencySatisfied(dep, progress, started));
    }

    /**
     * Returns true if the quest can no longer be done because the team chose another branch: a quest it depends on
     * allows only a limited number of the quests behind it, and that many are complete.
     */
    public boolean isExcluded(QuestDefinition quest, TeamQuestProgress progress) {
        return anyExclusion && isExcluded(quest, progress, new HashSet<>());
    }

    private boolean isExcluded(QuestDefinition quest, TeamQuestProgress progress, Set<String> visited) {
        if (progress.isQuestCompleted(quest.id()) || !visited.add(quest.id())) {
            return false;
        }
        for (String depId : quest.dependencies()) {
            QuestDefinition parent = book.resolveDependencyToQuest(depId);
            if (parent == null) {
                continue;
            }
            int limit = parent.extras().maxCompletableDependents();
            if (limit > 0 && directDependents(parent.id()).stream()
                    .filter(progress::isQuestCompleted).limit(limit).count() == limit) {
                return true;
            }
            if (isExcluded(parent, progress, visited)) {
                return true;
            }
        }
        return false;
    }

    /** Returns true if the tasks of an unfinished quest may make progress now. */
    public boolean canStart(QuestDefinition quest, TeamQuestProgress progress) {
        if (progress.isQuestCompleted(quest.id()) || isExcluded(quest, progress)) {
            return false;
        }
        String mode = quest.progressionMode();
        if (mode == null) {
            ChapterDefinition chapter = book.ownerChapter(quest.id());
            mode = chapter != null ? chapter.progressionMode() : book.progressionMode();
        }
        return "flexible".equalsIgnoreCase(mode) || areDependenciesMet(quest, progress);
    }

    /** Returns true if this task may make progress now; with sequential tasks, only the first unfinished one may. */
    public boolean canStart(QuestTask task, QuestDefinition quest, TeamQuestProgress progress) {
        if (!canStart(quest, progress)) {
            return false;
        }
        if (quest.extras().requireSequentialTasks()) {
            for (QuestTask before : quest.tasks()) {
                if (before.id().equals(task.id())) {
                    break;
                }
                if (progress.getTaskProgress(before.id()) < before.maxProgress()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Returns true if every non-optional task is done. A quest with only optional tasks needs one of them, a quest
     * without tasks needs none.
     */
    public boolean areRequiredTasksCompleted(QuestDefinition quest, TeamQuestProgress progress) {
        List<QuestTask> tasks = quest.tasks();
        if (tasks.isEmpty()) {
            return true;
        }
        boolean hasNonOptional = false;
        boolean anyOptionalDone = false;
        for (QuestTask task : tasks) {
            boolean done = progress.getTaskProgress(task.id()) >= task.maxProgress();
            if (task.optionalTask()) {
                if (done) {
                    anyOptionalDone = true;
                }
            } else {
                hasNonOptional = true;
                if (!done) {
                    return false;
                }
            }
        }
        return hasNonOptional || anyOptionalDone;
    }

    /**
     * Computes the {@link QuestState} of a quest for the given team progress.
     */
    public QuestState evaluateState(QuestDefinition quest, TeamQuestProgress progress) {
        if (progress.isQuestCompleted(quest.id())) {
            return QuestState.COMPLETED;
        }
        if (!areDependenciesMet(quest, progress) || isExcluded(quest, progress)) {
            return QuestState.LOCKED;
        }
        for (QuestTask task : quest.tasks()) {
            if (progress.getTaskProgress(task.id()) > 0L) {
                return QuestState.IN_PROGRESS;
            }
        }
        return QuestState.AVAILABLE;
    }

    /**
     * Evaluates whether a quest is shown in its chapter.
     */
    public boolean isVisible(QuestDefinition quest, TeamQuestProgress progress) {
        return isVisible(quest, progress, new HashMap<>());
    }

    private boolean isVisible(QuestDefinition quest, TeamQuestProgress progress, Map<String, Boolean> known) {
        Boolean before = known.putIfAbsent(quest.id(), true);
        if (before != null) {
            return before;
        }
        boolean visible = computeVisible(quest, progress, known);
        known.put(quest.id(), visible);
        return visible;
    }

    private boolean computeVisible(QuestDefinition quest, TeamQuestProgress progress, Map<String, Boolean> known) {
        if (progress.isQuestCompleted(quest.id())) {
            return true;
        }
        if (quest.invisible()) {
            int needed = quest.extras().invisibleUntilTasks();
            long done = quest.tasks().stream()
                    .filter(task -> progress.getTaskProgress(task.id()) >= task.maxProgress()).count();
            if (needed == 0 || done < needed) {
                return false;
            }
        }
        if (book.settings().hideExcludedQuests() && isExcluded(quest, progress)) {
            return false;
        }
        if (quest.dependencies().isEmpty()) {
            return true;
        }
        if (quest.extras().hideUntilDepsComplete() && !areDependenciesMet(quest, progress)) {
            return false;
        }
        if (quest.hideUntilDepsVisible()) {
            return quest.dependencies().stream().anyMatch(depId -> {
                QuestDefinition dep = book.resolveDependencyToQuest(depId);
                return dep == null || isVisible(dep, progress, known);
            });
        }
        return true;
    }

    public boolean areDetailsVisible(QuestDefinition quest, TeamQuestProgress progress) {
        return !quest.hideDetailsUntilStartable() || progress.isQuestCompleted(quest.id()) || canStart(quest, progress);
    }

    /**
     * Returns quests that directly depend on a quest or chapter.
     */
    public List<String> directDependents(String id) {
        return dependentsById.getOrDefault(id, List.of());
    }

    /**
     * Detects any cycles in the quest dependency graph. Returns an empty list for a valid DAG.
     */
    public List<List<String>> findCycles() {
        Map<String, Integer> color = new LinkedHashMap<>();
        List<List<String>> cycles = new ArrayList<>();
        List<String> stack = new ArrayList<>();

        for (String qid : book.questsById().keySet()) {
            if (!color.containsKey(qid)) {
                dfsCycles(qid, color, stack, cycles);
            }
        }
        return cycles;
    }

    private void dfsCycles(String node, Map<String, Integer> color, List<String> stack, List<List<String>> cycles) {
        color.put(node, 1);
        stack.add(node);
        QuestDefinition q = book.quest(node);
        if (q != null) {
            for (String depId : q.dependencies()) {
                QuestDefinition target = book.resolveDependencyToQuest(depId);
                if (target == null || target.id().equals(node)) {
                    continue;
                }
                int c = color.getOrDefault(target.id(), 0);
                if (c == 1) {
                    int idx = stack.indexOf(target.id());
                    List<String> cycle = new ArrayList<>(stack.subList(idx, stack.size()));
                    cycle.add(target.id());
                    cycles.add(List.copyOf(cycle));
                } else if (c == 0) {
                    dfsCycles(target.id(), color, stack, cycles);
                }
            }
        }
        stack.removeLast();
        color.put(node, 2);
    }
}
