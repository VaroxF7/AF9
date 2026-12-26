package novigen.client;

import java.util.List;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenBlocks;
import novigen.NovigenIceCaveBlocks;
import novigen.NovigenRibbenBlocks;
import novigen.client.cave.SulfurCubeRenderer;
import novigen.client.gui.NovigenSettingsScreen;
import novigen.client.gui.NovigenTitleBranding;
import novigen.client.sea.SeaAnimalRenderers;

/** Client-only start-up work of Novigen (settings screen, title branding, light and fog of the ice caves, the vibrant caverns, the sulfur caves and the seas, connected textures, animals), run through DistExecutor so a dedicated server never loads it. */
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
        HotSpringSteam.register();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(NovigenClientInit::renderLayers);
        modBus.addListener(SpreadModel::register);
        modBus.addListener(SpreadModel::passPositionOn);
        modBus.addListener(SeaAnimalRenderers::onRenderers);
        modBus.addListener(SeaAnimalRenderers::onLayers);
        modBus.addListener(SulfurCubeRenderer::onRenderers);
        modBus.addListener(OceanAtmosphere::onParticles);
        modBus.addListener(HotSpringSteam::onParticles);
    }

    /**
     * Blocks put together from solid and see-through parts are drawn as see-through as a whole. Their models name a layer for each part, which is enough for Forge, but
     * a mod that wraps every model for connected textures (Continuity) draws all parts in each of the block's layers: the grass came out a second time as a solid
     * green plate. With one layer for the whole block there is nothing to mix up.
     */
    @SuppressWarnings("deprecation") // the way that needs no model of its own for every layer of sand and stone
    private static void renderLayers(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (RegistryObject<Block> block : List.of(NovigenBlocks.PLANTED_SAND_LAYER, NovigenBlocks.PLANTED_GRAVEL_LAYER, NovigenIceCaveBlocks.FROSTROCK,
                    NovigenIceCaveBlocks.RIMED_FROSTROCK, NovigenIceCaveBlocks.GLACIAL_TILL)) {
                ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.cutout());
            }
            ItemBlockRenderTypes.setRenderLayer(NovigenRibbenBlocks.LIQUID.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(NovigenRibbenBlocks.FLOWING_LIQUID.get(), RenderType.translucent());
        });
    }
}
