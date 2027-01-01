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
 *
 * @param state what belongs to the receiving player; only filled in for a full snapshot
 */
public record QuestProgressDeltaPayload(ProgressDelta delta, PlayerState state) implements CustomPacketPayload {

    /**
     * @param claimed        rewards that cannot be claimed any more
     * @param pinned         quests pinned to the screen
     * @param cooldowns      quest to seconds until it can be repeated
     * @param rewardsBlocked true if the team cannot claim rewards at the moment
     */
    public record PlayerState(Set<String> claimed, Set<String> pinned, Map<String, Long> cooldowns,
                              boolean rewardsBlocked) {
        public static final PlayerState EMPTY = new PlayerState(Set.of(), Set.of(), Map.of(), false);
    }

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

        writeIds(buf, state.claimed());
        writeIds(buf, state.pinned());
        buf.writeVarInt(state.cooldowns().size());
        state.cooldowns().forEach((quest, seconds) -> {
            buf.writeUtf(quest, 64);
            buf.writeVarLong(seconds);
        });
        buf.writeBoolean(state.rewardsBlocked());
    }

    private static void writeIds(RegistryFriendlyByteBuf buf, Set<String> ids) {
        buf.writeVarInt(ids.size());
        ids.forEach(id -> buf.writeUtf(id, 64));
    }

    private static Set<String> readIds(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUtf(64));
        }
        return ids;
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

        Set<String> claimed = readIds(buf);
        Set<String> pinned = readIds(buf);
        int cooldownCount = buf.readVarInt();
        Map<String, Long> cooldowns = new LinkedHashMap<>();
        for (int i = 0; i < cooldownCount; i++) {
            cooldowns.put(buf.readUtf(64), buf.readVarLong());
        }

        return new QuestProgressDeltaPayload(
                new ProgressDelta(kind, teamId, tasks, completed, toasts, claimer, newlyClaimed, full),
                new PlayerState(claimed, pinned, cooldowns, buf.readBoolean())
        );
    }
}
