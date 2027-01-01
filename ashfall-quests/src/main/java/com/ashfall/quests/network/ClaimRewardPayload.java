package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: the player claims a reward, or all of them.
 *
 * @param choice the picked entry of a choice reward, else -1
 */
public record ClaimRewardPayload(String rewardId, boolean claimAll, int choice) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ClaimRewardPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "claim_reward"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClaimRewardPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUtf(payload.rewardId(), 64);
                buf.writeBoolean(payload.claimAll());
                buf.writeVarInt(payload.choice() + 1);
            },
            buf -> new ClaimRewardPayload(buf.readUtf(64), buf.readBoolean(), buf.readVarInt() - 1)
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
