package com.blakebr0.cucumber.client.handler;

import com.blakebr0.cucumber.Cucumber;
import com.blakebr0.cucumber.iface.IColored;
import net.minecraft.client.core.registries.ClientRegistries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class TintSourceHandler {
    @SubscribeEvent
    public void onRegisterItemTintSources(RegisterEvent event) {
        event.register(ClientRegistries.ITEM_TINT_SOURCE_TYPE, helper -> {
            helper.register(Cucumber.resource("item_colors"), IColored.ItemColors.MAP_CODEC);
            helper.register(Cucumber.resource("item_block_colors"), IColored.ItemBlockColors.MAP_CODEC);
        });
    }
}
