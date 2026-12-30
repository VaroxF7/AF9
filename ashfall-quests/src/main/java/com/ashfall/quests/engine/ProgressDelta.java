package com.ashfall.quests.engine;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Incremental progression delta emitted by {@link QuestProgressEngine} for network sync and client toasts.
 */
public record ProgressDelta(
        Kind kind,
        UUID teamId,
        Map<String, Long> taskProgressUpdates,
        Map<String, Long> newlyCompletedQuests,
        List<String> toastQuestIds,
        @Nullable UUID claimingPlayerId,
        Set<String> newlyClaimedRewards,
        boolean fullSnapshot
) {
    public enum Kind {
        FULL_SNAPSHOT,
        TASK_UPDATE,
        QUEST_COMPLETED,
        REWARD_CLAIMED,
        QUEST_RESET
    }
}
