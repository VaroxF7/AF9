package com.ashfall.quests.engine;

import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestLink;
import com.ashfall.quests.model.QuestTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Dependency DAG evaluator for {@link QuestBook}.
 *
 * <p>Supports:
 * <ul>
 *   <li>Dependencies targeting Quest IDs, QuestLink IDs (resolved to linked quest), or Task IDs.</li>
 *   <li>AND semantics ({@code minRequiredDependencies == 0}): all non-optional dependencies must be satisfied.</li>
 *   <li>OR / N-of-M semantics ({@code minRequiredDependencies > 0}): at least N dependencies must be satisfied.</li>
 *   <li>Optional quests &amp; optional tasks.</li>
 *   <li>Visibility rules ({@code invisible}, {@code hideUntilDepsVisible}, {@code hideDetailsUntilStartable}).</li>
 *   <li>Cycle detection and topological ordering.</li>
 * </ul>
 */
public final class DependencyGraph {

    private final QuestBook book;
    private final Map<String, List<String>> dependentsByQuestId;

    public DependencyGraph(QuestBook book) {
        this.book = Objects.requireNonNull(book, "book");
        Map<String, Set<String>> rev = new LinkedHashMap<>();
        for (QuestDefinition q : book.questsById().values()) {
            for (String depId : q.dependencies()) {
                QuestDefinition target = book.resolveDependencyToQuest(depId);
                if (target != null && !target.id().equals(q.id())) {
                    rev.computeIfAbsent(target.id(), k -> new LinkedHashSet<>()).add(q.id());
                }
            }
        }
        Map<String, List<String>> immutable = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> e : rev.entrySet()) {
            immutable.put(e.getKey(), List.copyOf(e.getValue()));
        }
        this.dependentsByQuestId = Collections.unmodifiableMap(immutable);
    }

    public QuestBook book() {
        return book;
    }

    /**
     * Evaluates whether a single dependency ID (quest ID, quest_link ID, or task ID) is satisfied.
     */
    public boolean isDependencySatisfied(String depId, TeamQuestProgress progress) {
        QuestDefinition directQuest = book.quest(depId);
        if (directQuest != null) {
            return progress.isQuestCompleted(directQuest.id());
        }
        QuestLink link = book.link(depId);
        if (link != null) {
            return progress.isQuestCompleted(link.linkedQuestId());
        }
        QuestTask task = book.task(depId);
        if (task != null) {
            if (progress.getTaskProgress(task.id()) >= task.maxProgress()) {
                return true;
            }
            QuestDefinition owner = book.ownerQuestForTask(depId);
            return owner != null && progress.isQuestCompleted(owner.id());
        }
        // Unknown/external ID that wasn't archived: do not soft-lock progression
        return true;
    }

    /**
     * Returns true if the quest's dependency prerequisites are satisfied for {@code progress}.
     */
    public boolean areDependenciesMet(QuestDefinition quest, TeamQuestProgress progress) {
        List<String> deps = quest.dependencies();
        if (deps.isEmpty()) {
            return true;
        }
        int minReq = quest.minRequiredDependencies();
        if (minReq > 0) {
            int satisfied = 0;
            for (String depId : deps) {
                if (isDependencySatisfied(depId, progress)) {
                    satisfied++;
                    if (satisfied >= minReq) {
                        return true;
                    }
                }
            }
            return false;
        }

        // AND mode: all non-optional dependencies must be completed.
        // If ALL dependencies are marked optional, at least one must be satisfied only if minReq > 0;
        // otherwise standard FTB semantics treat optional dependency quests as non-blocking unless all are optional.
        boolean hasRequired = false;
        for (String depId : deps) {
            QuestDefinition depQuest = book.resolveDependencyToQuest(depId);
            boolean depIsOptional = depQuest != null && depQuest.optional();
            if (!depIsOptional) {
                hasRequired = true;
                if (!isDependencySatisfied(depId, progress)) {
                    return false;
                }
            }
        }
        if (hasRequired) {
            return true;
        }
        // All dependencies are optional quests: allow if any is satisfied or none exist
        for (String depId : deps) {
            if (isDependencySatisfied(depId, progress)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if every non-optional task of the quest has reached its target progress.
     */
    public boolean areRequiredTasksCompleted(QuestDefinition quest, TeamQuestProgress progress) {
        List<QuestTask> tasks = quest.tasks();
        if (tasks.isEmpty()) {
            return false;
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
        if (!areDependenciesMet(quest, progress)) {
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
     * Evaluates whether a quest should be visible on the client canvas.
     */
    public boolean isVisible(QuestDefinition quest, TeamQuestProgress progress) {
        if (progress.isQuestCompleted(quest.id())) {
            return true;
        }
        if (quest.invisible()) {
            return areDependenciesMet(quest, progress);
        }
        if (quest.hideUntilDepsVisible()) {
            for (String depId : quest.dependencies()) {
                QuestDefinition depQuest = book.resolveDependencyToQuest(depId);
                if (depQuest != null && !isVisible(depQuest, progress)) {
                    return false;
                }
            }
        }
        return true;
    }

    public boolean areDetailsVisible(QuestDefinition quest, TeamQuestProgress progress) {
        if (!quest.hideDetailsUntilStartable()) {
            return true;
        }
        QuestState state = evaluateState(quest, progress);
        return state != QuestState.LOCKED;
    }

    /**
     * Returns quests that directly depend on {@code questId}.
     */
    public List<String> directDependents(String questId) {
        return dependentsByQuestId.getOrDefault(questId, List.of());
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
