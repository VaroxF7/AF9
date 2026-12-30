package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.ProgressDelta;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * S2C incremental (or full login snapshot) quest progression &amp; toast notification payload.
 */
public record QuestProgressDeltaPayload(ProgressDelta delta, Set<String> playerClaimedSnapshot) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<QuestProgressDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "progress_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestProgressDeltaPayload> STREAM_CODEC =
            CustomPacketPayload.codec(QuestProgressDeltaPayload::write, QuestProgressDeltaPayload::read);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(delta.kind());
        buf.writeUUID(delta.teamId());
        buf.writeBoolean(delta.fullSnapshot());

        buf.writeVarInt(delta.taskProgressUpdates().size());
        for (Map.Entry<String, Long> e : delta.taskProgressUpdates().entrySet()) {
            buf.writeUtf(e.getKey(), 64);
            buf.writeVarLong(e.getValue());
        }

        buf.writeVarInt(delta.newlyCompletedQuests().size());
        for (Map.Entry<String, Long> e : delta.newlyCompletedQuests().entrySet()) {
            buf.writeUtf(e.getKey(), 64);
            buf.writeVarLong(e.getValue());
        }

        buf.writeVarInt(delta.toastQuestIds().size());
        for (String qid : delta.toastQuestIds()) {
            buf.writeUtf(qid, 64);
        }

        buf.writeBoolean(delta.claimingPlayerId() != null);
        if (delta.claimingPlayerId() != null) {
            buf.writeUUID(delta.claimingPlayerId());
        }

        buf.writeVarInt(delta.newlyClaimedRewards().size());
        for (String rid : delta.newlyClaimedRewards()) {
            buf.writeUtf(rid, 64);
        }

        buf.writeVarInt(playerClaimedSnapshot.size());
        for (String rid : playerClaimedSnapshot) {
            buf.writeUtf(rid, 64);
        }
    }

    private static QuestProgressDeltaPayload read(RegistryFriendlyByteBuf buf) {
        ProgressDelta.Kind kind = buf.readEnum(ProgressDelta.Kind.class);
        UUID teamId = buf.readUUID();
        boolean full = buf.readBoolean();

        int tCount = buf.readVarInt();
        Map<String, Long> tasks = new LinkedHashMap<>(tCount);
        for (int i = 0; i < tCount; i++) {
            tasks.put(buf.readUtf(64), buf.readVarLong());
        }

        int qCount = buf.readVarInt();
        Map<String, Long> completed = new LinkedHashMap<>(qCount);
        for (int i = 0; i < qCount; i++) {
            completed.put(buf.readUtf(64), buf.readVarLong());
        }

        int toastCount = buf.readVarInt();
        List<String> toasts = new ArrayList<>(toastCount);
        for (int i = 0; i < toastCount; i++) {
            toasts.add(buf.readUtf(64));
        }

        UUID claimer = buf.readBoolean() ? buf.readUUID() : null;

        int rCount = buf.readVarInt();
        Set<String> newlyClaimed = new LinkedHashSet<>(rCount);
        for (int i = 0; i < rCount; i++) {
            newlyClaimed.add(buf.readUtf(64));
        }

        int snapCount = buf.readVarInt();
        Set<String> claimSnap = new LinkedHashSet<>(snapCount);
        for (int i = 0; i < snapCount; i++) {
            claimSnap.add(buf.readUtf(64));
        }

        return new QuestProgressDeltaPayload(
                new ProgressDelta(kind, teamId, tasks, completed, toasts, claimer, newlyClaimed, full),
                claimSnap
        );
    }
}
