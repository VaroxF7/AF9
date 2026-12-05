package com.af9.core.network;

import com.af9.core.datacenter.RackUI;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client, sent just before a server rack's screen opens: which page it opens on (-1 the rack's, else the bay whose
 * module's screen it is). The window packet follows it, so the client knows by the time it builds the screen.
 */
public record RackPagePacket(BlockPos pos, int page) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos);
        buffer.writeVarInt(page + 1);
    }

    public static RackPagePacket decode(FriendlyByteBuf buffer) {
        return new RackPagePacket(buffer.readBlockPos(), buffer.readVarInt() - 1);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> RackUI.setPendingPage(pos, page));
    }
}
