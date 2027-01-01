package com.ashfall.space;

import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.NewDatapackRegistryEvent;

import com.ashfall.space.client.SpaceClient;
import com.ashfall.space.net.SpaceNetwork;
import com.ashfall.space.planet.Planet;
import com.ashfall.space.planet.SpaceEnvironment;

/** Ashfall Space: rockets, planets and survival in space. All code and art is our own work. */
@Mod(AshfallSpace.MOD_ID)
public final class AshfallSpace {
    public static final String MOD_ID = "ashfall_space";

    public AshfallSpace(IEventBus modBus, ModContainer container) {
        SpaceRegistry.register(modBus);
        modBus.addListener(SpaceNetwork::register);
        modBus.addListener((NewDatapackRegistryEvent event) -> event.worldRegistry(Planet.REGISTRY, Planet.CODEC, Planet.CODEC));
        SpaceEnvironment.register(NeoForge.EVENT_BUS);
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            SpaceClient.register(modBus, NeoForge.EVENT_BUS);
        }
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
