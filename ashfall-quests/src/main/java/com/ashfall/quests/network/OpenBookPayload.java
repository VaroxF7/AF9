package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: opens the quest book, at an object if the id is not empty.
 */
public record OpenBookPayload(String id) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenBookPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "open_book"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenBookPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUtf(payload.id(), 64);
            },
            buf -> new OpenBookPayload(buf.readUtf(64))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
