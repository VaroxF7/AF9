package com.ashfall.quests.team;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Clean-room quest team model (supports auto solo teams and multiplayer parties).
 */
public final class QuestTeam {

    private final UUID teamId;
    private String name;
    private UUID ownerId;
    private TeamColor color;
    private final boolean party;
    private final Set<UUID> members;
    private final Set<UUID> pendingInvites;
    private final long createdAtEpochMs;

    public QuestTeam(
            UUID teamId,
            String name,
            UUID ownerId,
            TeamColor color,
            boolean party,
            Set<UUID> members,
            Set<UUID> pendingInvites,
            long createdAtEpochMs
    ) {
        this.teamId = Objects.requireNonNull(teamId, "teamId");
        this.name = Objects.requireNonNull(name, "name");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.color = color == null ? TeamColor.AQUA : color;
        this.party = party;
        this.members = new LinkedHashSet<>(members == null ? Set.of(ownerId) : members);
        this.members.add(ownerId);
        this.pendingInvites = new LinkedHashSet<>(pendingInvites == null ? Set.of() : pendingInvites);
        this.createdAtEpochMs = createdAtEpochMs;
    }

    public UUID teamId() {
        return teamId;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public UUID ownerId() {
        return ownerId;
    }

    public void setOwnerId(UUID ownerId) {
        Objects.requireNonNull(ownerId, "ownerId");
        if (!members.contains(ownerId)) {
            throw new IllegalArgumentException("New owner must be a member of the team");
        }
        this.ownerId = ownerId;
    }

    public TeamColor color() {
        return color;
    }

    public void setColor(TeamColor color) {
        this.color = Objects.requireNonNull(color, "color");
    }

    public boolean isParty() {
        return party;
    }

    public Set<UUID> members() {
        return Collections.unmodifiableSet(members);
    }

    public boolean hasMember(UUID playerId) {
        return members.contains(playerId);
    }

    void addMember(UUID playerId) {
        members.add(Objects.requireNonNull(playerId, "playerId"));
        pendingInvites.remove(playerId);
    }

    boolean removeMember(UUID playerId) {
        return members.remove(playerId);
    }

    public Set<UUID> pendingInvites() {
        return Collections.unmodifiableSet(pendingInvites);
    }

    public boolean isInvited(UUID playerId) {
        return pendingInvites.contains(playerId);
    }

    void addInvite(UUID playerId) {
        pendingInvites.add(Objects.requireNonNull(playerId, "playerId"));
    }

    boolean removeInvite(UUID playerId) {
        return pendingInvites.remove(playerId);
    }

    public long createdAtEpochMs() {
        return createdAtEpochMs;
    }

    public Snapshot snapshot() {
        return new Snapshot(
                teamId,
                name,
                ownerId,
                color,
                party,
                Set.copyOf(members),
                Set.copyOf(pendingInvites),
                createdAtEpochMs
        );
    }

    public record Snapshot(
            UUID teamId,
            String name,
            UUID ownerId,
            TeamColor color,
            boolean party,
            Set<UUID> members,
            Set<UUID> pendingInvites,
            long createdAtEpochMs
    ) {
    }
}
