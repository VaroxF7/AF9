package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S payload sent when a player clicks a checkmark task in the Quest Book screen.
 */
public record CompleteCheckmarkPayload(String taskId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CompleteCheckmarkPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "complete_checkmark"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CompleteCheckmarkPayload> STREAM_CODEC =
            CustomPacketPayload.codec(
                    (payload, buf) -> buf.writeUtf(payload.taskId(), 64),
                    buf -> new CompleteCheckmarkPayload(buf.readUtf(64))
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
