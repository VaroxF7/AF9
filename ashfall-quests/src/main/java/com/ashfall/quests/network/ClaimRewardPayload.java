package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S payload sent when a player claims a single reward or triggers "Claim All".
 */
public record ClaimRewardPayload(String rewardId, boolean claimAll) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ClaimRewardPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "claim_reward"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClaimRewardPayload> STREAM_CODEC =
            CustomPacketPayload.codec(
                    (payload, buf) -> {
                        buf.writeUtf(payload.rewardId() == null ? "" : payload.rewardId(), 64);
                        buf.writeBoolean(payload.claimAll());
                    },
                    buf -> new ClaimRewardPayload(buf.readUtf(64), buf.readBoolean())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
