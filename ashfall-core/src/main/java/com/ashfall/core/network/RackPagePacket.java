package com.ashfall.core.network;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.datacenter.RackUI;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server to client, sent just before a server rack's screen opens: which page it opens on (-1 the rack's, else the bay whose
 * module's screen it is). The window packet follows it, so the client knows by the time it builds the screen.
 */
public record RackPagePacket(BlockPos pos, int page) implements CustomPacketPayload {

    public static final Type<RackPagePacket> TYPE = new Type<>(AshfallCore.id("rack_page"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RackPagePacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RackPagePacket::pos,
            ByteBufCodecs.VAR_INT, packet -> packet.page + 1,
            (pos, page) -> new RackPagePacket(pos, page - 1));

    @Override
    public Type<RackPagePacket> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        RackUI.setPendingPage(pos, page);
    }
}
