package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.team.QuestTeam;
import com.ashfall.quests.team.TeamColor;
import com.ashfall.quests.team.TeamDelta;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * S2C incremental (or initial full snapshot) team synchronization payload.
 */
public record TeamDeltaPayload(TeamDelta delta) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TeamDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "team_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TeamDeltaPayload> STREAM_CODEC =
            CustomPacketPayload.codec(TeamDeltaPayload::write, TeamDeltaPayload::read);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(delta.kind());
        buf.writeVarInt(delta.upsertedTeams().size());
        for (QuestTeam.Snapshot snap : delta.upsertedTeams()) {
            buf.writeUUID(snap.teamId());
            buf.writeUtf(snap.name(), 64);
            buf.writeUUID(snap.ownerId());
            buf.writeEnum(snap.color());
            buf.writeBoolean(snap.party());
            buf.writeVarInt(snap.members().size());
            for (UUID m : snap.members()) {
                buf.writeUUID(m);
            }
            buf.writeVarInt(snap.pendingInvites().size());
            for (UUID inv : snap.pendingInvites()) {
                buf.writeUUID(inv);
            }
            buf.writeVarLong(snap.createdAtEpochMs());
        }
        buf.writeVarInt(delta.removedTeamIds().size());
        for (UUID rem : delta.removedTeamIds()) {
            buf.writeUUID(rem);
        }
        writeOptionalUuid(buf, delta.playerId());
        writeOptionalUuid(buf, delta.oldTeamId());
        writeOptionalUuid(buf, delta.newTeamId());
    }

    private static TeamDeltaPayload read(RegistryFriendlyByteBuf buf) {
        TeamDelta.Kind kind = buf.readEnum(TeamDelta.Kind.class);
        int upsertCount = buf.readVarInt();
        List<QuestTeam.Snapshot> upserts = new ArrayList<>(upsertCount);
        for (int i = 0; i < upsertCount; i++) {
            UUID teamId = buf.readUUID();
            String name = buf.readUtf(64);
            UUID ownerId = buf.readUUID();
            TeamColor color = buf.readEnum(TeamColor.class);
            boolean party = buf.readBoolean();
            int memCount = buf.readVarInt();
            Set<UUID> members = new LinkedHashSet<>(memCount);
            for (int m = 0; m < memCount; m++) {
                members.add(buf.readUUID());
            }
            int invCount = buf.readVarInt();
            Set<UUID> invites = new LinkedHashSet<>(invCount);
            for (int inv = 0; inv < invCount; inv++) {
                invites.add(buf.readUUID());
            }
            long created = buf.readVarLong();
            upserts.add(new QuestTeam.Snapshot(teamId, name, ownerId, color, party, members, invites, created));
        }
        int remCount = buf.readVarInt();
        List<UUID> removed = new ArrayList<>(remCount);
        for (int i = 0; i < remCount; i++) {
            removed.add(buf.readUUID());
        }
        UUID playerId = readOptionalUuid(buf);
        UUID oldTeam = readOptionalUuid(buf);
        UUID newTeam = readOptionalUuid(buf);
        return new TeamDeltaPayload(new TeamDelta(kind, upserts, removed, playerId, oldTeam, newTeam));
    }

    private static void writeOptionalUuid(RegistryFriendlyByteBuf buf, UUID id) {
        buf.writeBoolean(id != null);
        if (id != null) {
            buf.writeUUID(id);
        }
    }

    private static UUID readOptionalUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }
}
