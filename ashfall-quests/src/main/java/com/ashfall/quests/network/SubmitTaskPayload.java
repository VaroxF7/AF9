package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: the player clicked a task, to check it off or to hand something in.
 */
public record SubmitTaskPayload(String taskId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SubmitTaskPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "submit_task"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SubmitTaskPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUtf(payload.taskId(), 64);
            },
            buf -> new SubmitTaskPayload(buf.readUtf(64))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
