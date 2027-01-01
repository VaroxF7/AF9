package com.ashfall.space.net;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import com.ashfall.space.client.ClientHooks;
import com.ashfall.space.entity.RocketEntity;

public final class SpaceNetwork {
    private SpaceNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(OpenPlanetMapPayload.TYPE, OpenPlanetMapPayload.CODEC, (payload, context) -> context.enqueueWork(() -> ClientHooks.openPlanetMap(payload.rocket())));
        registrar.playToServer(FlyToPayload.TYPE, FlyToPayload.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && player.getVehicle() instanceof RocketEntity rocket) {
                rocket.flyTo(player, payload.planet());
            }
        }));
    }
}
