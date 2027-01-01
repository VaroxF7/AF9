package com.ashfall.space.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import com.ashfall.space.AshfallSpace;

/** From the pilot: the planet picked on the map. */
public record FlyToPayload(Identifier planet) implements CustomPacketPayload {
    public static final Type<FlyToPayload> TYPE = new Type<>(AshfallSpace.id("fly_to"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlyToPayload> CODEC = StreamCodec.composite(Identifier.STREAM_CODEC, FlyToPayload::planet, FlyToPayload::new);

    @Override
    public Type<FlyToPayload> type() {
        return TYPE;
    }
}
