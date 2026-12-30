package com.blakebr0.cucumber.client.handler;

import com.blakebr0.cucumber.Cucumber;
import com.blakebr0.cucumber.client.properties.CustomBowPullProperty;
import com.blakebr0.cucumber.client.properties.CustomCrossbowPullProperty;
import net.minecraft.client.core.registries.ClientRegistries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ItemModelPropertyHandler {
    @SubscribeEvent
    public void onRegisterRangeSelectItemModelProperties(RegisterEvent event) {
        event.register(ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, helper -> {
            helper.register(Cucumber.resource("custom_bow_pull"), CustomBowPullProperty.MAP_CODEC);
            helper.register(Cucumber.resource("custom_crossbow_pull"), CustomCrossbowPullProperty.MAP_CODEC);
        });
    }
}
