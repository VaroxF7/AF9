package com.ashfall.quests.team;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Clean-room in-memory & persistence-ready team registry backing {@code /team} commands
 * and team-shared quest progression.
 *
 * <p>Every player automatically receives a deterministic solo team (teamId == playerId)
 * on join. Creating or joining a party moves the player into the party while retaining
 * solo fallback on leave/kick.
 */
public final class TeamRegistry {

    private final Map<UUID, QuestTeam> teamsById = new LinkedHashMap<>();
    private final Map<UUID, UUID> playerToTeam = new LinkedHashMap<>();
    private final List<Consumer<TeamDelta>> listeners = new CopyOnWriteArrayList<>();

    public void addDeltaListener(Consumer<TeamDelta> listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeDeltaListener(Consumer<TeamDelta> listener) {
        listeners.remove(listener);
    }

    private void emit(TeamDelta delta) {
        for (Consumer<TeamDelta> listener : listeners) {
            listener.accept(delta);
        }
    }

    /**
     * Ensures the player belongs to a team; creates a solo team (ID == playerId) on first join.
     */
    public synchronized QuestTeam ensureSoloTeam(UUID playerId, String playerName) {
        Objects.requireNonNull(playerId, "playerId");
        UUID existingTeamId = playerToTeam.get(playerId);
        if (existingTeamId != null) {
            QuestTeam existing = teamsById.get(existingTeamId);
            if (existing != null) {
                return existing;
            }
        }
        QuestTeam solo = teamsById.get(playerId);
        if (solo == null) {
            String safeName = (playerName == null || playerName.isBlank()) ? playerId.toString().substring(0, 8) : playerName;
            solo = new QuestTeam(
                    playerId,
                    safeName,
                    playerId,
                    pickDefaultColor(playerId),
                    false,
                    Set.of(playerId),
                    Set.of(),
                    System.currentTimeMillis()
            );
            teamsById.put(playerId, solo);
        } else {
            solo.addMember(playerId);
        }
        playerToTeam.put(playerId, playerId);
        emit(TeamDelta.upsert(solo.snapshot()));
        return solo;
    }

    /**
     * Creates a new party owned by {@code ownerId}. The player must not already be in a party.
     */
    public synchronized OperationResult<QuestTeam> createParty(UUID ownerId, String ownerName, String partyName) {
        Objects.requireNonNull(ownerId, "ownerId");
        String trimmed = partyName == null ? "" : partyName.trim();
        if (trimmed.isEmpty() || trimmed.length() > 32) {
            return OperationResult.error("Team name must be between 1 and 32 characters.");
        }
        QuestTeam current = ensureSoloTeam(ownerId, ownerName);
        if (current.isParty()) {
            return OperationResult.error("You are already in party '" + current.name() + "'. Leave it first.");
        }
        for (QuestTeam t : teamsById.values()) {
            if (t.isParty() && t.name().equalsIgnoreCase(trimmed)) {
                return OperationResult.error("A team named '" + trimmed + "' already exists.");
            }
        }

        UUID partyId = UUID.randomUUID();
        QuestTeam party = new QuestTeam(
                partyId,
                trimmed,
                ownerId,
                current.color(),
                true,
                Set.of(ownerId),
                Set.of(),
                System.currentTimeMillis()
        );
        teamsById.put(partyId, party);
        playerToTeam.put(ownerId, partyId);

        emit(TeamDelta.playerMoved(ownerId, current.teamId(), partyId, List.of(party.snapshot()), List.of()));
        return OperationResult.ok(party, "Created team '" + trimmed + "'.");
    }

    /**
     * Invites {@code targetId} into the actor's party. Only the party owner may invite.
     */
    public synchronized OperationResult<QuestTeam> invite(UUID actorId, UUID targetId) {
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(targetId, "targetId");
        if (actorId.equals(targetId)) {
            return OperationResult.error("You cannot invite yourself.");
        }
        QuestTeam party = getTeamOf(actorId).orElse(null);
        if (party == null || !party.isParty()) {
            return OperationResult.error("Create a party with /team create <name> before inviting players.");
        }
        if (!party.ownerId().equals(actorId)) {
            return OperationResult.error("Only the team owner can invite players.");
        }
        if (party.hasMember(targetId)) {
            return OperationResult.error("That player is already in your team.");
        }
        party.addInvite(targetId);
        emit(TeamDelta.upsert(party.snapshot()));
        return OperationResult.ok(party, "Invited player to team '" + party.name() + "'.");
    }

    /**
     * Accepts a pending party invite. If {@code teamNameOrNull} is null, accepts the single/most-recent invite.
     */
    public synchronized OperationResult<QuestTeam> acceptInvite(
            UUID targetId,
            String targetName,
            @Nullable String teamNameOrNull
    ) {
        Objects.requireNonNull(targetId, "targetId");
        QuestTeam current = ensureSoloTeam(targetId, targetName);
        if (current.isParty()) {
            return OperationResult.error("Leave your current party '" + current.name() + "' before accepting an invite.");
        }

        List<QuestTeam> matching = new ArrayList<>();
        for (QuestTeam team : teamsById.values()) {
            if (team.isParty() && team.isInvited(targetId)) {
                if (teamNameOrNull == null || teamNameOrNull.isBlank()
                        || team.name().equalsIgnoreCase(teamNameOrNull.trim())) {
                    matching.add(team);
                }
            }
        }
        if (matching.isEmpty()) {
            return OperationResult.error(teamNameOrNull == null
                    ? "You have no pending team invites."
                    : "No pending invite found for team '" + teamNameOrNull + "'.");
        }
        if (matching.size() > 1 && (teamNameOrNull == null || teamNameOrNull.isBlank())) {
            return OperationResult.error("Multiple invites pending; specify a team name: /team accept <name>.");
        }

        QuestTeam targetParty = matching.getFirst();
        UUID oldTeamId = current.teamId();
        targetParty.addMember(targetId);
        playerToTeam.put(targetId, targetParty.teamId());

        emit(TeamDelta.playerMoved(
                targetId,
                oldTeamId,
                targetParty.teamId(),
                List.of(targetParty.snapshot()),
                List.of()
        ));
        return OperationResult.ok(targetParty, "Joined team '" + targetParty.name() + "'.");
    }

    /**
     * Leaves the player's current party and returns them to their solo team.
     * If the leaving player was the owner, ownership transfers to the next member, or the party is dissolved if empty.
     */
    public synchronized OperationResult<QuestTeam> leave(UUID playerId, String playerName) {
        Objects.requireNonNull(playerId, "playerId");
        QuestTeam current = getTeamOf(playerId).orElse(null);
        if (current == null || !current.isParty()) {
            return OperationResult.error("You are not in a party.");
        }
        return removeFromParty(current, playerId, playerName, "Left team '" + current.name() + "'.");
    }

    /**
     * Kicks {@code targetId} from the actor's party. Only the owner may kick other members.
     */
    public synchronized OperationResult<QuestTeam> kick(UUID actorId, UUID targetId, String targetName) {
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(targetId, "targetId");
        if (actorId.equals(targetId)) {
            return OperationResult.error("Use /team leave to leave your own team.");
        }
        QuestTeam party = getTeamOf(actorId).orElse(null);
        if (party == null || !party.isParty()) {
            return OperationResult.error("You are not in a party.");
        }
        if (!party.ownerId().equals(actorId)) {
            return OperationResult.error("Only the team owner can kick members.");
        }
        if (!party.hasMember(targetId)) {
            return OperationResult.error("That player is not in your team.");
        }
        return removeFromParty(party, targetId, targetName, "Kicked player from team '" + party.name() + "'.");
    }

    private OperationResult<QuestTeam> removeFromParty(
            QuestTeam party,
            UUID memberId,
            String memberName,
            String successMsg
    ) {
        UUID oldPartyId = party.teamId();
        party.removeMember(memberId);

        List<QuestTeam.Snapshot> upserted = new ArrayList<>();
        List<UUID> removed = new ArrayList<>();

        if (party.members().isEmpty()) {
            teamsById.remove(oldPartyId);
            removed.add(oldPartyId);
        } else {
            if (party.ownerId().equals(memberId)) {
                party.setOwnerId(party.members().iterator().next());
            }
            upserted.add(party.snapshot());
        }

        // Restore solo team
        QuestTeam solo = teamsById.get(memberId);
        if (solo == null) {
            String safeName = (memberName == null || memberName.isBlank()) ? memberId.toString().substring(0, 8) : memberName;
            solo = new QuestTeam(
                    memberId,
                    safeName,
                    memberId,
                    pickDefaultColor(memberId),
                    false,
                    Set.of(memberId),
                    Set.of(),
                    System.currentTimeMillis()
            );
            teamsById.put(memberId, solo);
        } else {
            solo.addMember(memberId);
        }
        playerToTeam.put(memberId, solo.teamId());
        upserted.add(solo.snapshot());

        emit(TeamDelta.playerMoved(memberId, oldPartyId, solo.teamId(), upserted, removed));
        return OperationResult.ok(solo, successMsg);
    }

    /**
     * Changes the team's display color. In a party, only the owner can change color.
     */
    public synchronized OperationResult<QuestTeam> setColor(UUID actorId, TeamColor color) {
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(color, "color");
        QuestTeam team = getTeamOf(actorId).orElse(null);
        if (team == null) {
            return OperationResult.error("You do not have a team yet.");
        }
        if (team.isParty() && !team.ownerId().equals(actorId)) {
            return OperationResult.error("Only the team owner can change the team color.");
        }
        team.setColor(color);
        emit(TeamDelta.upsert(team.snapshot()));
        return OperationResult.ok(team, "Set team color to " + color.id() + ".");
    }

    public synchronized Optional<QuestTeam> getTeam(UUID teamId) {
        return Optional.ofNullable(teamsById.get(teamId));
    }

    public synchronized Optional<QuestTeam> getTeamOf(UUID playerId) {
        UUID tid = playerToTeam.get(playerId);
        return tid == null ? Optional.empty() : Optional.ofNullable(teamsById.get(tid));
    }

    public synchronized UUID getTeamIdOrSelf(UUID playerId) {
        return playerToTeam.getOrDefault(playerId, playerId);
    }

    public synchronized List<QuestTeam> listAllTeams() {
        return List.copyOf(teamsById.values());
    }

    public synchronized List<QuestTeam> listParties() {
        return teamsById.values().stream().filter(QuestTeam::isParty).toList();
    }

    public synchronized List<QuestTeam> listPendingInvitesFor(UUID playerId) {
        return teamsById.values().stream()
                .filter(t -> t.isParty() && t.isInvited(playerId))
                .toList();
    }

    public synchronized TeamDelta fullSnapshotDelta() {
        return TeamDelta.fullSnapshot(teamsById.values().stream().map(QuestTeam::snapshot).toList());
    }

    /**
     * Applies an incremental {@link TeamDelta} on the client side (or restores a full snapshot).
     */
    public synchronized void applyDelta(TeamDelta delta) {
        Objects.requireNonNull(delta, "delta");
        if (delta.kind() == TeamDelta.Kind.FULL_SNAPSHOT) {
            teamsById.clear();
            playerToTeam.clear();
        }
        for (UUID removed : delta.removedTeamIds()) {
            QuestTeam old = teamsById.remove(removed);
            if (old != null) {
                for (UUID m : old.members()) {
                    if (removed.equals(playerToTeam.get(m))) {
                        playerToTeam.remove(m);
                    }
                }
            }
        }
        for (QuestTeam.Snapshot snap : delta.upsertedTeams()) {
            QuestTeam team = new QuestTeam(
                    snap.teamId(),
                    snap.name(),
                    snap.ownerId(),
                    snap.color(),
                    snap.party(),
                    snap.members(),
                    snap.pendingInvites(),
                    snap.createdAtEpochMs()
            );
            teamsById.put(snap.teamId(), team);
            for (UUID m : snap.members()) {
                // Party membership takes precedence over dormant solo team
                UUID existingId = playerToTeam.get(m);
                QuestTeam existing = existingId == null ? null : teamsById.get(existingId);
                if (existing == null || team.isParty() || !existing.isParty()) {
                    playerToTeam.put(m, snap.teamId());
                }
            }
        }
        if (delta.playerId() != null && delta.newTeamId() != null) {
            playerToTeam.put(delta.playerId(), delta.newTeamId());
        }
    }

    /**
     * Bulk-loads teams from persistence without emitting network deltas.
     */
    public synchronized void loadSnapshots(Collection<QuestTeam.Snapshot> snapshots, Map<UUID, UUID> assignments) {
        teamsById.clear();
        playerToTeam.clear();
        for (QuestTeam.Snapshot snap : snapshots) {
            teamsById.put(snap.teamId(), new QuestTeam(
                    snap.teamId(),
                    snap.name(),
                    snap.ownerId(),
                    snap.color(),
                    snap.party(),
                    snap.members(),
                    snap.pendingInvites(),
                    snap.createdAtEpochMs()
            ));
        }
        if (assignments != null && !assignments.isEmpty()) {
            playerToTeam.putAll(assignments);
        } else {
            // Reconstruct mapping giving parties precedence over solo teams
            for (QuestTeam t : teamsById.values()) {
                if (!t.isParty()) {
                    for (UUID m : t.members()) {
                        playerToTeam.put(m, t.teamId());
                    }
                }
            }
            for (QuestTeam t : teamsById.values()) {
                if (t.isParty()) {
                    for (UUID m : t.members()) {
                        playerToTeam.put(m, t.teamId());
                    }
                }
            }
        }
    }

    public synchronized Map<UUID, UUID> playerAssignments() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(playerToTeam));
    }

    private static TeamColor pickDefaultColor(UUID id) {
        TeamColor[] palette = {
                TeamColor.AQUA, TeamColor.GREEN, TeamColor.GOLD, TeamColor.LIGHT_PURPLE,
                TeamColor.YELLOW, TeamColor.BLUE, TeamColor.RED, TeamColor.DARK_AQUA
        };
        return palette[Math.floorMod(id.hashCode(), palette.length)];
    }

    public record OperationResult<T>(boolean success, @Nullable T value, String message) {
        public static <T> OperationResult<T> ok(T value, String message) {
            return new OperationResult<>(true, value, message);
        }

        public static <T> OperationResult<T> error(String message) {
            return new OperationResult<>(false, null, message);
        }
    }
}
