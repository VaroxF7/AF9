package com.ashfall.quests.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Less common quest settings. Field names in {@link #fromMap} are those of the quest files.
 */
public record QuestExtras(
        DependencyRequirement dependencyRequirement,
        boolean requireSequentialTasks,
        boolean hideUntilDepsComplete,
        boolean hideTextUntilComplete,
        int invisibleUntilTasks,
        int maxCompletableDependents,
        int repeatCooldownSeconds,
        boolean ignoreRewardBlocking,
        List<String> tags,
        Map<String, RewardOptions> rewardOptions
) {
    public static final QuestExtras DEFAULT = new QuestExtras(
            DependencyRequirement.ALL_COMPLETED, false, false, false, 0, 0, 0, false, List.of(), Map.of());

    public enum DependencyRequirement {
        ALL_COMPLETED(false, false),
        ONE_COMPLETED(true, false),
        ALL_STARTED(false, true),
        ONE_STARTED(true, true);

        private final boolean one;
        private final boolean started;

        DependencyRequirement(boolean one, boolean started) {
            this.one = one;
            this.started = started;
        }

        public boolean needsOnlyOne() {
            return one;
        }

        public boolean needsOnlyStarted() {
            return started;
        }

        public static DependencyRequirement byName(String name) {
            for (DependencyRequirement r : values()) {
                if (r.name().equalsIgnoreCase(name)) {
                    return r;
                }
            }
            return ALL_COMPLETED;
        }
    }

    public QuestExtras {
        tags = tags == null ? List.of() : List.copyOf(tags);
        rewardOptions = rewardOptions == null ? Map.of() : Map.copyOf(rewardOptions);
        invisibleUntilTasks = Math.max(0, invisibleUntilTasks);
        maxCompletableDependents = Math.max(0, maxCompletableDependents);
        repeatCooldownSeconds = Math.max(0, repeatCooldownSeconds);
    }

    public RewardOptions rewardOptions(String rewardId) {
        return rewardOptions.getOrDefault(rewardId, RewardOptions.DEFAULT);
    }

    /**
     * @param quest   the raw quest
     * @param chapter the raw chapter, whose defaults apply where the quest says nothing
     */
    public static QuestExtras fromMap(Map<String, ?> quest, Map<String, ?> chapter, Map<String, RewardOptions> rewards) {
        return new QuestExtras(
                DependencyRequirement.byName(RawData.string(quest, "dependency_requirement", "")),
                RawData.bool(quest, List.of("require_sequential_tasks"),
                        RawData.bool(chapter, "require_sequential_tasks", false)),
                RawData.bool(quest, List.of("hide_until_deps_complete"),
                        RawData.bool(chapter, "hide_quest_until_deps_complete", false)),
                RawData.bool(quest, List.of("hide_text_until_complete"),
                        RawData.bool(chapter, "hide_text_until_complete", false)),
                (int) RawData.integer(quest, "invisible_until_tasks", 0),
                (int) RawData.integer(quest, "max_completable_deps", 0),
                (int) RawData.integer(quest, "repeat_cooldown", 0),
                RawData.bool(quest, "ignore_reward_blocking", false),
                RawData.strings(quest.get("tags")),
                rewards
        );
    }

    /** The settings that differ from the default, readable by {@link #fromMap}. Reward options are not included. */
    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (dependencyRequirement != DependencyRequirement.ALL_COMPLETED) {
            out.put("dependency_requirement", dependencyRequirement.name().toLowerCase(Locale.ROOT));
        }
        if (requireSequentialTasks) out.put("require_sequential_tasks", true);
        if (hideUntilDepsComplete) out.put("hide_until_deps_complete", true);
        if (hideTextUntilComplete) out.put("hide_text_until_complete", true);
        if (invisibleUntilTasks > 0) out.put("invisible_until_tasks", invisibleUntilTasks);
        if (maxCompletableDependents > 0) out.put("max_completable_deps", maxCompletableDependents);
        if (repeatCooldownSeconds > 0) out.put("repeat_cooldown", repeatCooldownSeconds);
        if (ignoreRewardBlocking) out.put("ignore_reward_blocking", true);
        if (!tags.isEmpty()) out.put("tags", tags);
        return out;
    }
}
