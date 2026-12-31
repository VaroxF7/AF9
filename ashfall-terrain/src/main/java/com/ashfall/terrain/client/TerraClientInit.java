package com.ashfall.terrain.client;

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
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraIceCaveBlocks;
import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.client.cave.SulfurCubeRenderer;
import com.ashfall.terrain.client.gui.TerraSettingsScreen;
import com.ashfall.terrain.client.gui.TerraTitleBranding;
import com.ashfall.terrain.client.sea.SeaAnimalRenderers;

/** Client-only start-up work of Terra (settings screen, title branding, light and fog of the ice caves, the vibrant caverns, the sulfur caves and the seas, connected textures, animals), run through DistExecutor so a dedicated server never loads it. */
public final class TerraClientInit {

    private TerraClientInit() {}

    public static void register() {
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new TerraSettingsScreen(parent))
        );
        TerraTitleBranding.register();
        CaveAtmosphere.register();
        OceanAtmosphere.register();
        HotSpringSteam.register();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(TerraClientInit::renderLayers);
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
            for (RegistryObject<Block> block : List.of(TerraBlocks.PLANTED_SAND_LAYER, TerraBlocks.PLANTED_GRAVEL_LAYER, TerraIceCaveBlocks.FROSTROCK,
                    TerraIceCaveBlocks.RIMED_FROSTROCK, TerraIceCaveBlocks.GLACIAL_TILL)) {
                ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.cutout());
            }
            ItemBlockRenderTypes.setRenderLayer(TerraRibbenBlocks.LIQUID.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(TerraRibbenBlocks.FLOWING_LIQUID.get(), RenderType.translucent());
        });
    }
}
