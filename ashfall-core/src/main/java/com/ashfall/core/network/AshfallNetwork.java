package com.ashfall.core.network;

import com.ashfall.core.AshfallCore;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Ashfall Core's packets, server to client only: the orbital ring's death screen ({@link RingDeathPacket}) and the page a
 * server rack's screen opens on ({@link RackPagePacket}).
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID)
public final class AshfallNetwork {

    private AshfallNetwork() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(RingDeathPacket.TYPE, RingDeathPacket.CODEC, RingDeathPacket::handle);
        registrar.playToClient(RackPagePacket.TYPE, RackPagePacket.CODEC, RackPagePacket::handle);
    }

    /** A server rack's screen is about to open on this page (-1: the rack's own). */
    public static void sendRackPage(ServerPlayer player, BlockPos pos, int page) {
        PacketDistributor.sendToPlayer(player, new RackPagePacket(pos, page));
    }

    /** The player was killed by an orbital station's light ring: show its death screen. */
    public static void sendRingDeath(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new RingDeathPacket());
    }
}
