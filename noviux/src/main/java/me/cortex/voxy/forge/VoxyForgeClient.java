package me.cortex.voxy.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Client-only setup of the mod, split out of {@link VoxyForge}: its lambdas and listeners name client classes (renderers, dimension effects),
 * which a dedicated server refuses to load ("Attempted to load class ... for invalid dist DEDICATED_SERVER") as soon as the mod class is
 * verified. This class is only touched on the client.
 */
final class VoxyForgeClient {
    private VoxyForgeClient() {}

    static void init() {
        me.cortex.voxy.lodsync.client.LodSyncClient.init();
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ClientHooks::clientSetup);
        MinecraftForge.EVENT_BUS.register(ClientHooks.class);
        MinecraftForge.EVENT_BUS.register(SaturationPass.class);
        FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.client.event.RegisterClientReloadListenersEvent e) ->
                e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> { ClientHooks.RELOAD_PENDING = true; me.cortex.voxy.forge.bc.BetterClouds.invalidate(); }));
        NoviuxBeacons.init();
        MinecraftForge.EVENT_BUS.register(NoviuxBeaconRender.class);
        Autotest.register();
        MinecraftForge.EVENT_BUS.register(NoviuxCommands.class);
        MinecraftForge.EVENT_BUS.register(NoviuxDebugText.class);
        MinecraftForge.EVENT_BUS.register(SeedGenHud.class);
        //FarFeeder is the optional pregenerator (Noviux page, OFF by default, explicit exception to "never touch the server" approved by Janne 2026-11-14):
        //registered, but every handler returns immediately while the option is off, so with it off the server is not touched at all.
        //Janne 2026-11-14: the server must not generate chunks, only chunks the player loads are recorded: FarFeeder is no longer registered
        //MinecraftForge.EVENT_BUS.register(FarFeeder.class);
        //Noviux clouds: the overworld effects instance with the cloud hook replaces the vanilla one
        FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent e) ->
                e.register(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD.location(), new NoviuxClouds.Effects()));
        if (net.minecraftforge.fml.ModList.get().isLoaded("embeddium")) {
            FMLJavaModLoadingContext.get().getModEventBus().addListener(NoviuxOptions::registerKey);
            MinecraftForge.EVENT_BUS.register(NoviuxOptions.class);
            FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(NoviuxOptions::registerPage));
        }
    }
}
