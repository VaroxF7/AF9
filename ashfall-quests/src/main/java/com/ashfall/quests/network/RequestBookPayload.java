package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: the player switched the language and needs the texts of the quest book in it.
 */
public record RequestBookPayload(String locale) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<RequestBookPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "request_book"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBookPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUtf(payload.locale(), 32);
            },
            buf -> new RequestBookPayload(buf.readUtf(32))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
