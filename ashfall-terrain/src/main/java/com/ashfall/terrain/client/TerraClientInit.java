package com.ashfall.terrain.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import com.ashfall.terrain.client.cave.SulfurCubeRenderer;
import com.ashfall.terrain.client.gui.TerraSettingsScreen;
import com.ashfall.terrain.client.gui.TerraTitleBranding;
import com.ashfall.terrain.client.sea.SeaAnimalRenderers;

/** Client-only start-up work of Terra (settings screen, title branding, light and fog of the ice caves, the vibrant caverns, the sulfur caves and the seas, connected textures, animals), called on a client only, so a dedicated server never loads it. */
public final class TerraClientInit {

    private TerraClientInit() {}

    public static void register(IEventBus modBus, ModContainer container) {
        IConfigScreenFactory settings = (mod, parent) -> new TerraSettingsScreen(parent);
        container.registerExtensionPoint(IConfigScreenFactory.class, settings);
        TerraTitleBranding.register();
        CaveAtmosphere.register();
        OceanAtmosphere.register();
        TintedLightmap.register();
        HotSpringSteam.register();
        SpreadModel.register(modBus);
        RibbenLiquidLook.register(modBus);
        modBus.addListener(SeaAnimalRenderers::onRegister);
        modBus.addListener(SeaAnimalRenderers::onLayers);
        modBus.addListener(SulfurCubeRenderer::onRegister);
        modBus.addListener(OceanAtmosphere::onSetup);
        modBus.addListener(HotSpringSteam::onRegister);
    }
}
