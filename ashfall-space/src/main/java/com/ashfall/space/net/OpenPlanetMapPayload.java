package com.ashfall.space.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.ashfall.space.AshfallSpace;

/** To the pilot: the rocket is in orbit, show the planet map. */
public record OpenPlanetMapPayload(int rocket) implements CustomPacketPayload {
    public static final Type<OpenPlanetMapPayload> TYPE = new Type<>(AshfallSpace.id("open_planet_map"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPlanetMapPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenPlanetMapPayload::rocket, OpenPlanetMapPayload::new);

    @Override
    public Type<OpenPlanetMapPayload> type() {
        return TYPE;
    }
}
