package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: show or hide the working area of the loader whose screen is open. */
public record WorkingAreaPacket(BlockPos pos, boolean visible) {

    public static void encode(WorkingAreaPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.pos);
        buffer.writeBoolean(packet.visible);
    }

    public static WorkingAreaPacket decode(FriendlyByteBuf buffer) {
        return new WorkingAreaPacket(buffer.readBlockPos(), buffer.readBoolean());
    }

    public static void handle(WorkingAreaPacket packet, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            // only the screen that is open for that loader may change it, and from within reach
            if (!(player.containerMenu instanceof FuelLoaderMenu menu) || !menu.pos().equals(packet.pos)) return;
            if (player.distanceToSqr(packet.pos.getCenter()) > 64) return;
            if (player.level().getBlockEntity(packet.pos) instanceof WorkingArea area) area.setWorkingAreaVisible(packet.visible);
        });
        ctx.setPacketHandled(true);
    }
}
