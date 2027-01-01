package com.dtteam.dynamictreesplus.event;

import com.dtteam.dynamictrees.event.DataGenerationStreamEvent;
import com.dtteam.dynamictreesplus.DynamicTreesPlus;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = DynamicTreesPlus.MOD_ID)
public class GenerateLootTableHandler {

    @SubscribeEvent
    public static void onLootTableProviderGenerate(final DataGenerationStreamEvent event) {
        CapProperties.REGISTRY.dataGenerationStream(event.getModId()).forEach(capProperties -> {
            if (capProperties.shouldGenerateBlockDrops()) {
                event.getMap().put(ResourceKey.create(Registries.LOOT_TABLE, capProperties.getBlockLootTableName()),
                        capProperties.createBlockDrops(event.getRegistries()));
            }
            if (capProperties.shouldGenerateDrops()) {
                event.getMap().put(ResourceKey.create(Registries.LOOT_TABLE, capProperties.getLootTableName()),
                        capProperties.createDrops(event.getRegistries()));
            }
        });
    }

}
