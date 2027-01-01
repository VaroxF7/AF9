package com.ashfall.core.compat.powah;

import com.ashfall.core.AshfallCore;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** The mold cache of {@link OrbRecipes} is dropped when the recipes change (a reload, a join, a server start). */
public final class OrbMoldEvents {

    private OrbMoldEvents() {}

    @EventBusSubscriber(modid = AshfallCore.MOD_ID)
    public static final class Common {

        @SubscribeEvent
        public static void onSync(OnDatapackSyncEvent event) {
            OrbRecipes.invalidateMolds();
        }

        @SubscribeEvent
        public static void onStarted(ServerStartedEvent event) {
            OrbRecipes.invalidateMolds();
        }
    }

    @EventBusSubscriber(modid = AshfallCore.MOD_ID, value = Dist.CLIENT)
    public static final class Client {

        @SubscribeEvent
        public static void onRecipes(RecipesUpdatedEvent event) {
            OrbRecipes.invalidateMolds();
        }
    }
}
