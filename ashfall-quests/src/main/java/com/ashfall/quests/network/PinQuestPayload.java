package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: the player pins a quest to the screen or takes it off.
 */
public record PinQuestPayload(String questId, boolean pinned) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PinQuestPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "pin_quest"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PinQuestPayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUtf(payload.questId(), 64);
                buf.writeBoolean(payload.pinned());
            },
            buf -> new PinQuestPayload(buf.readUtf(64), buf.readBoolean())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
