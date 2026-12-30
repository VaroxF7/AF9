package com.ashfall.quests.team;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Incremental mutation event emitted by {@link TeamRegistry} for NeoForge {@code CustomPacketPayload} sync.
 */
public record TeamDelta(
        Kind kind,
        List<QuestTeam.Snapshot> upsertedTeams,
        List<UUID> removedTeamIds,
        @Nullable UUID playerId,
        @Nullable UUID oldTeamId,
        @Nullable UUID newTeamId
) {
    public enum Kind {
        FULL_SNAPSHOT,
        UPSERT_TEAM,
        REMOVE_TEAM,
        PLAYER_MOVED
    }

    public static TeamDelta fullSnapshot(List<QuestTeam.Snapshot> teams) {
        return new TeamDelta(Kind.FULL_SNAPSHOT, List.copyOf(teams), List.of(), null, null, null);
    }

    public static TeamDelta upsert(QuestTeam.Snapshot team) {
        return new TeamDelta(Kind.UPSERT_TEAM, List.of(team), List.of(), null, null, null);
    }

    public static TeamDelta remove(UUID teamId) {
        return new TeamDelta(Kind.REMOVE_TEAM, List.of(), List.of(teamId), null, null, null);
    }

    public static TeamDelta playerMoved(
            UUID playerId,
            @Nullable UUID oldTeamId,
            UUID newTeamId,
            List<QuestTeam.Snapshot> affectedTeams,
            List<UUID> removedTeams
    ) {
        return new TeamDelta(
                Kind.PLAYER_MOVED,
                List.copyOf(affectedTeams),
                List.copyOf(removedTeams),
                playerId,
                oldTeamId,
                newTeamId
        );
    }
}
