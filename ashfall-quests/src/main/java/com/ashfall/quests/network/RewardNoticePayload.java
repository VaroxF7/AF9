package com.ashfall.quests.network;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * S2C: tells the player what a reward gave.
 *
 * @param icon may be empty
 */
public record RewardNoticePayload(ItemStack icon, Component text) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<RewardNoticePayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "reward_notice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RewardNoticePayload> STREAM_CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, payload.icon());
                ComponentSerialization.STREAM_CODEC.encode(buf, payload.text());
            },
            buf -> new RewardNoticePayload(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
                    ComponentSerialization.STREAM_CODEC.decode(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
