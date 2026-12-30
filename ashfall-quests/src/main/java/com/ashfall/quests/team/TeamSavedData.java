package com.ashfall.quests.team;

import com.ashfall.quests.AshfallQuests;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * World-level {@link SavedData} persisting {@link TeamRegistry} in Minecraft 26.4.1 via {@link SavedDataType}.
 */
public final class TeamSavedData extends SavedData {

    private static final Codec<UUID> UUID_STRING_CODEC = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    private static final Codec<QuestTeam.Snapshot> TEAM_SNAPSHOT_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            UUID_STRING_CODEC.fieldOf("team_id").forGetter(QuestTeam.Snapshot::teamId),
            Codec.STRING.fieldOf("name").forGetter(QuestTeam.Snapshot::name),
            UUID_STRING_CODEC.fieldOf("owner_id").forGetter(QuestTeam.Snapshot::ownerId),
            Codec.STRING.optionalFieldOf("color", TeamColor.AQUA.id())
                    .xmap(s -> TeamColor.byId(s).orElse(TeamColor.AQUA), TeamColor::id)
                    .forGetter(QuestTeam.Snapshot::color),
            Codec.BOOL.optionalFieldOf("party", false).forGetter(QuestTeam.Snapshot::party),
            UUID_STRING_CODEC.listOf().optionalFieldOf("members", List.of())
                    .xmap(l -> (Set<UUID>) new LinkedHashSet<>(l), ArrayList::new)
                    .forGetter(QuestTeam.Snapshot::members),
            UUID_STRING_CODEC.listOf().optionalFieldOf("pending_invites", List.of())
                    .xmap(l -> (Set<UUID>) new LinkedHashSet<>(l), ArrayList::new)
                    .forGetter(QuestTeam.Snapshot::pendingInvites),
            Codec.LONG.optionalFieldOf("created_at", 0L).forGetter(QuestTeam.Snapshot::createdAtEpochMs)
    ).apply(inst, QuestTeam.Snapshot::new));

    public static final Codec<TeamSavedData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            TEAM_SNAPSHOT_CODEC.listOf().optionalFieldOf("teams", List.of())
                    .forGetter(TeamSavedData::encodeSnapshots),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("assignments", Map.of())
                    .forGetter(TeamSavedData::encodeAssignments)
    ).apply(inst, TeamSavedData::fromCodec));

    public static final SavedDataType<TeamSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "teams"),
            TeamSavedData::new,
            CODEC
    );

    private final TeamRegistry registry = new TeamRegistry();

    public TeamSavedData() {
        this.registry.addDeltaListener(delta -> this.setDirty());
    }

    private static TeamSavedData fromCodec(List<QuestTeam.Snapshot> snapshots, Map<String, String> rawAssignments) {
        TeamSavedData data = new TeamSavedData();
        Map<UUID, UUID> assignments = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : rawAssignments.entrySet()) {
            try {
                assignments.put(UUID.fromString(e.getKey()), UUID.fromString(e.getValue()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        data.registry.loadSnapshots(snapshots, assignments);
        return data;
    }

    private List<QuestTeam.Snapshot> encodeSnapshots() {
        return registry.listAllTeams().stream().map(QuestTeam::snapshot).toList();
    }

    private Map<String, String> encodeAssignments() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<UUID, UUID> e : registry.playerAssignments().entrySet()) {
            out.put(e.getKey().toString(), e.getValue().toString());
        }
        return out;
    }

    public TeamRegistry registry() {
        return registry;
    }

    public static TeamSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(TYPE);
    }
}
