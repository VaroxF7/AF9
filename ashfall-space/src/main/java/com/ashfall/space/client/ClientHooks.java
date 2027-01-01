package com.ashfall.space.client;

import net.minecraft.client.Minecraft;

import com.ashfall.space.entity.RocketEntity;

/** What common code may ask of the client. Only ever called there. */
public final class ClientHooks {
    private ClientHooks() {}

    public static void openPlanetMap(int rocketId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(rocketId) instanceof RocketEntity rocket) {
            mc.gui.setScreen(new PlanetMapScreen(rocket));
        }
    }
}
