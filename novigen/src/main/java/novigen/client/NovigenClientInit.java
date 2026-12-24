package novigen.client;

import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import novigen.client.gui.NovigenSettingsScreen;
import novigen.client.gui.NovigenTitleBranding;
import novigen.client.sea.SeaAnimalRenderers;

/** Client-only start-up work of Novigen (settings screen, title branding, light and fog of the ice caves, the vibrant caverns and the seas, connected textures, sea animals), run through DistExecutor so a dedicated server never loads it. */
public final class NovigenClientInit {

    private NovigenClientInit() {}

    public static void register() {
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new NovigenSettingsScreen(parent))
        );
        NovigenTitleBranding.register();
        CaveAtmosphere.register();
        OceanAtmosphere.register();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(SpreadModel::register);
        modBus.addListener(SpreadModel::passPositionOn);
        modBus.addListener(SeaAnimalRenderers::onRenderers);
        modBus.addListener(SeaAnimalRenderers::onLayers);
        modBus.addListener(OceanAtmosphere::onParticles);
    }
}
