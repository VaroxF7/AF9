package com.ashfall.terrain.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import com.ashfall.terrain.api.AshfallTerrainApi;
import com.ashfall.terrain.client.gui.AshfallSettingsScreen;
import com.ashfall.terrain.client.gui.AshfallTitleBranding;

/** Client-only entry point for Ashfall Terrain (config screen factory + title screen branding). */
@Mod(value = AshfallTerrainApi.MOD_ID, dist = Dist.CLIENT)
public final class AshfallClientInit {

    public AshfallClientInit(IEventBus modBus, ModContainer modContainer) {
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class,
                (container, parent) -> new AshfallSettingsScreen(parent)
        );
        AshfallTitleBranding.register();
    }
}
