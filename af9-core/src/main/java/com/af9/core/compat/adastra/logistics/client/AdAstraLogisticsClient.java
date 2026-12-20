package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.AdAstraLogistics;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** The client side of the rocket logistics: screens and renderers (with Ad Astra loaded only). */
public final class AdAstraLogisticsClient {

    private AdAstraLogisticsClient() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(AdAstraLogisticsClient::clientSetup);
        modBus.addListener(AdAstraLogisticsClient::registerRenderers);
        modBus.addListener(AdAstraLogisticsClient::registerModels);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(AdAstraLogistics.FUEL_LOADER_MENU.get(), FuelLoaderScreen::new);
            MenuScreens.register(AdAstraLogistics.CARGO_LOADER_MENU.get(), CargoLoaderScreen::new);
            MenuScreens.register(AdAstraLogistics.CARGO_ROCKET_MENU.get(), CargoRocketScreen::new);
        });
    }

    private static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(CargoRocketRenderer.MODEL);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        BlockEntityRendererProvider provider = WorkingAreaRenderer::new;
        event.registerBlockEntityRenderer(AdAstraLogistics.FUEL_LOADER_TILE.get(), provider);
        event.registerEntityRenderer(AdAstraLogistics.CARGO_ROCKET.get(), CargoRocketRenderer::new);
    }
}
