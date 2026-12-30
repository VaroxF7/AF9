package com.blakebr0.mysticalagriculture.client.handler;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.client.properties.ExperienceCapsuleProperty;
import com.blakebr0.mysticalagriculture.client.properties.SoulJarProperty;
import net.minecraft.client.core.registries.ClientRegistries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ItemModelPropertyHandler {
    @SubscribeEvent
    public void onRegisterSelectItemModelProperty(RegisterEvent event) {
        event.register(ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, helper -> {
            helper.register(MysticalAgriculture.resource("experience_capsule"), ExperienceCapsuleProperty.MAP_CODEC);
            helper.register(MysticalAgriculture.resource("soul_jar"), SoulJarProperty.MAP_CODEC);
        });
    }
}
