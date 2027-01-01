package com.ashfall.quests.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Mutable per-team quest progression state with per-player reward claim tracking.
 *
 * <p>Task progress and quest completion are shared across all members of a team,
 * while individual rewards are claimed per-player (unless marked {@code teamReward=true}).
 */
public final class TeamQuestProgress {

    private final UUID teamId;
    private final Map<String, Long> taskProgress = new LinkedHashMap<>();
    private final Map<String, Long> completedQuests = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> playerClaimedRewards = new LinkedHashMap<>();
    private final Set<String> teamClaimedRewards = new LinkedHashSet<>();
    private final Map<String, Long> cooldowns = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> pinnedQuests = new LinkedHashMap<>();
    private boolean rewardsBlocked;

    public TeamQuestProgress(UUID teamId) {
        this.teamId = Objects.requireNonNull(teamId, "teamId");
    }

    public UUID teamId() {
        return teamId;
    }

    public long getTaskProgress(String taskId) {
        return taskProgress.getOrDefault(taskId, 0L);
    }

    public boolean setTaskProgress(String taskId, long value) {
        long clamped = Math.max(0L, value);
        long prev = taskProgress.getOrDefault(taskId, 0L);
        if (prev == clamped) {
            return false;
        }
        if (clamped == 0L) {
            taskProgress.remove(taskId);
        } else {
            taskProgress.put(taskId, clamped);
        }
        return true;
    }

    public Map<String, Long> allTaskProgress() {
        return Collections.unmodifiableMap(taskProgress);
    }

    public boolean isQuestCompleted(String questId) {
        return completedQuests.containsKey(questId);
    }

    public long getQuestCompletedAt(String questId) {
        return completedQuests.getOrDefault(questId, 0L);
    }

    public boolean markQuestCompleted(String questId, long epochMs) {
        if (completedQuests.containsKey(questId)) {
            return false;
        }
        completedQuests.put(questId, epochMs);
        return true;
    }

    public boolean unmarkQuestCompleted(String questId) {
        return completedQuests.remove(questId) != null;
    }

    public Map<String, Long> allCompletedQuests() {
        return Collections.unmodifiableMap(completedQuests);
    }

    public boolean isRewardClaimed(UUID playerId, String rewardId, boolean isTeamReward) {
        if (isTeamReward) {
            return teamClaimedRewards.contains(rewardId);
        }
        Set<String> claimed = playerClaimedRewards.get(playerId);
        return claimed != null && claimed.contains(rewardId);
    }

    public boolean markRewardClaimed(UUID playerId, String rewardId, boolean isTeamReward) {
        if (isTeamReward) {
            return teamClaimedRewards.add(rewardId);
        }
        return playerClaimedRewards.computeIfAbsent(playerId, k -> new LinkedHashSet<>()).add(rewardId);
    }

    public void resetQuestForRepeat(String questId, Iterable<String> taskIds, Iterable<String> rewardIds) {
        completedQuests.remove(questId);
        for (String tid : taskIds) {
            taskProgress.remove(tid);
        }
        for (String rid : rewardIds) {
            unclaimReward(rid);
        }
    }

    /** Takes back a claim, for everyone in the team. */
    public void unclaimReward(String rewardId) {
        teamClaimedRewards.remove(rewardId);
        playerClaimedRewards.values().forEach(claimed -> claimed.remove(rewardId));
    }

    /** Until when (epoch milliseconds) a repeatable quest cannot be started again; 0 if it can. */
    public long cooldownUntil(String questId) {
        return cooldowns.getOrDefault(questId, 0L);
    }

    public void setCooldownUntil(String questId, long epochMs) {
        if (epochMs <= 0L) {
            cooldowns.remove(questId);
        } else {
            cooldowns.put(questId, epochMs);
        }
    }

    public Map<String, Long> allCooldowns() {
        return Collections.unmodifiableMap(cooldowns);
    }

    public boolean rewardsBlocked() {
        return rewardsBlocked;
    }

    public void setRewardsBlocked(boolean blocked) {
        rewardsBlocked = blocked;
    }

    public Set<String> pinnedQuests(UUID playerId) {
        return Collections.unmodifiableSet(pinnedQuests.getOrDefault(playerId, Set.of()));
    }

    /** Pins are personal; they live here because they are saved with the team. */
    public void setPinned(UUID playerId, String questId, boolean pinned) {
        if (pinned) {
            pinnedQuests.computeIfAbsent(playerId, k -> new LinkedHashSet<>()).add(questId);
        } else if (pinnedQuests.containsKey(playerId)) {
            pinnedQuests.get(playerId).remove(questId);
        }
    }

    public Map<UUID, Set<String>> allPinnedQuests() {
        return copyOfSets(pinnedQuests);
    }

    public Map<UUID, Set<String>> allPlayerClaimedRewards() {
        return copyOfSets(playerClaimedRewards);
    }

    private static Map<UUID, Set<String>> copyOfSets(Map<UUID, Set<String>> source) {
        Map<UUID, Set<String>> copy = new LinkedHashMap<>();
        source.forEach((player, ids) -> copy.put(player, Collections.unmodifiableSet(ids)));
        return Collections.unmodifiableMap(copy);
    }

    public Set<String> allTeamClaimedRewards() {
        return Collections.unmodifiableSet(teamClaimedRewards);
    }

    /**
     * Merges progress from another team (e.g., when a solo player joins/creates a party).
     * Takes the maximum progress for each task and unions completed quests and player claims.
     */
    public void mergeFrom(TeamQuestProgress other) {
        for (Map.Entry<String, Long> e : other.taskProgress.entrySet()) {
            taskProgress.merge(e.getKey(), e.getValue(), Math::max);
        }
        for (Map.Entry<String, Long> e : other.completedQuests.entrySet()) {
            completedQuests.merge(e.getKey(), e.getValue(), Math::min);
        }
        for (Map.Entry<UUID, Set<String>> e : other.playerClaimedRewards.entrySet()) {
            playerClaimedRewards.computeIfAbsent(e.getKey(), k -> new LinkedHashSet<>()).addAll(e.getValue());
        }
        teamClaimedRewards.addAll(other.teamClaimedRewards);
        other.cooldowns.forEach((quest, until) -> cooldowns.merge(quest, until, Math::max));
        other.pinnedQuests.forEach((player, ids) ->
                pinnedQuests.computeIfAbsent(player, k -> new LinkedHashSet<>()).addAll(ids));
    }

    public void clearAll() {
        taskProgress.clear();
        completedQuests.clear();
        playerClaimedRewards.clear();
        teamClaimedRewards.clear();
        cooldowns.clear();
    }
}
