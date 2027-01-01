package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: one piece of the packed quest book, see {@link com.ashfall.quests.model.QuestFiles#pack()}.
 */
public record BookChunkPayload(int index, int total, byte[] bytes) implements CustomPacketPayload {

    public static final int MAX_BYTES = 200_000;

    public static final CustomPacketPayload.Type<BookChunkPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "book_chunk"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BookChunkPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeVarInt(payload.index());
                buf.writeVarInt(payload.total());
                buf.writeByteArray(payload.bytes());
            },
            buf -> new BookChunkPayload(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_BYTES))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
