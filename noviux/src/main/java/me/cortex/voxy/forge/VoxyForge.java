package me.cortex.voxy.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Local-only Forge 1.20.1 port of Voxy. Personal use, do not redistribute. */
@Mod("voxy")
public final class VoxyForge {
    public VoxyForge() {
        // both sides: the server shares its world generation settings with joining players (SeedGen on clients needs the seed)
        me.cortex.voxy.seedgen.net.SeedNet.register();
        MinecraftForge.EVENT_BUS.register(me.cortex.voxy.seedgen.net.SeedNet.class);
        // both sides: the server (dedicated, or the host's game) records LODs of every loaded chunk to hand to players
        MinecraftForge.EVENT_BUS.register(me.cortex.voxy.server.LodServer.class);
        // both sides: multiplayer LOD sync (the server lists, sends and accepts LOD sections; see lodsync)
        me.cortex.voxy.lodsync.LodNet.register();
        MinecraftForge.EVENT_BUS.register(me.cortex.voxy.lodsync.LodSyncServer.class);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            VoxyForgeClient.init();
        } else if (System.getProperty("noviux.seedgen.selfcheck") != null && net.minecraftforge.fml.ModList.get().isLoaded("novigen")) {
            // developers only: compares SeedGen's chunks with the ones this server generates, then stops the server
            MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStartedEvent event) -> me.cortex.voxy.seedgen.core.SeedSelfCheck.run(event.getServer()));
        }
    }
}
