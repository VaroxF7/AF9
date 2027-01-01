package com.ashfall.quests.network;

import com.ashfall.quests.client.AshfallQuestsClientState;
import com.ashfall.quests.neoforge.AshfallQuestsServerRuntime;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

/**
 * Registers all Ashfall Quests {@code CustomPacketPayload} codecs and handlers.
 */
public final class AshfallQuestsNetwork {

    private static final String PROTOCOL_VERSION = "2";

    private AshfallQuestsNetwork() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);

        registrar.playToClient(
                TeamDeltaPayload.TYPE,
                TeamDeltaPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> AshfallQuestsClientState.onTeamDelta(payload.delta()))
        );

        registrar.playToClient(
                QuestProgressDeltaPayload.TYPE,
                QuestProgressDeltaPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        AshfallQuestsClientState.onProgressDelta(payload.delta(), payload.state()))
        );

        registrar.playToClient(
                BookChunkPayload.TYPE,
                BookChunkPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> AshfallQuestsClientState.onBookChunk(payload))
        );

        registrar.playToClient(
                RewardNoticePayload.TYPE,
                RewardNoticePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        AshfallQuestsClientState.onRewardNotice(payload.icon(), payload.text()))
        );

        registrar.playToClient(
                OpenBookPayload.TYPE,
                OpenBookPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> AshfallQuestsClientState.openBook(payload.id()))
        );

        toServer(registrar, SubmitTaskPayload.TYPE, SubmitTaskPayload.STREAM_CODEC,
                (player, payload) -> AshfallQuestsServerRuntime.handleTaskClick(player, payload.taskId()));
        toServer(registrar, ClaimRewardPayload.TYPE, ClaimRewardPayload.STREAM_CODEC,
                (player, payload) -> AshfallQuestsServerRuntime.handleRewardClaim(
                        player, payload.rewardId(), payload.claimAll(), payload.choice()));
        toServer(registrar, PinQuestPayload.TYPE, PinQuestPayload.STREAM_CODEC,
                (player, payload) -> AshfallQuestsServerRuntime.handlePin(
                        player, payload.questId(), payload.pinned()));
        toServer(registrar, RequestBookPayload.TYPE, RequestBookPayload.STREAM_CODEC,
                (player, payload) -> AshfallQuestsServerRuntime.handleBookRequest(player, payload.locale()));
    }

    private static <T extends CustomPacketPayload> void toServer(
            PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<ServerPlayer, T> handler
    ) {
        registrar.playToServer(type, codec, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                handler.accept(player, payload);
            }
        }));
    }
}
