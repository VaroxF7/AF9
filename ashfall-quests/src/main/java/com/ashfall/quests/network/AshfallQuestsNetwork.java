package com.ashfall.quests.network;

import com.ashfall.quests.client.AshfallQuestsClientState;
import com.ashfall.quests.neoforge.AshfallQuestsServerRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers all Ashfall Quests {@code CustomPacketPayload} codecs and handlers.
 */
public final class AshfallQuestsNetwork {

    private static final String PROTOCOL_VERSION = "1";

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
                        AshfallQuestsClientState.onProgressDelta(payload.delta(), payload.playerClaimedSnapshot()))
        );

        registrar.playToServer(
                CompleteCheckmarkPayload.TYPE,
                CompleteCheckmarkPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        AshfallQuestsServerRuntime.handleCheckmarkClick(sp, payload.taskId());
                    }
                })
        );

        registrar.playToServer(
                ClaimRewardPayload.TYPE,
                ClaimRewardPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        AshfallQuestsServerRuntime.handleRewardClaim(sp, payload.rewardId(), payload.claimAll());
                    }
                })
        );
    }
}
