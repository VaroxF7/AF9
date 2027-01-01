package com.ashfall.core.network;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.client.RingDeathOverlay;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: the receiving player was just killed by an orbital station's light ring. No data. */
public record RingDeathPacket() implements CustomPacketPayload {

    public static final Type<RingDeathPacket> TYPE = new Type<>(AshfallCore.id("ring_death"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingDeathPacket> CODEC = StreamCodec.unit(new RingDeathPacket());

    @Override
    public Type<RingDeathPacket> type() {
        return TYPE;
    }

    /** Main thread; the overlay class only loads on the client. */
    public void handle(IPayloadContext context) {
        RingDeathOverlay.trigger();
    }
}
