package com.blakebr0.mysticalagriculture.data;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.data.generator.BlockModelJsonGenerator;
import com.blakebr0.mysticalagriculture.data.generator.BlockTagsJsonGenerator;
import com.blakebr0.mysticalagriculture.data.generator.ItemModelJsonGenerator;
import com.blakebr0.mysticalagriculture.data.generator.ItemTagsJsonGenerator;
import com.blakebr0.mysticalagriculture.data.generator.RecipeJsonGenerator;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.data.recipes.RecipeProvider;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.util.Set;

public final class ModDataGenerators {
    @SubscribeEvent
    public void onGatherData(GatherDataEvent.Client event) {
        var lookupProvider = event.registries();

        event.addProvider(BlockModelJsonGenerator::new);
        event.addProvider(ItemModelJsonGenerator::new);

        event.addProvider(output -> DatapackBuiltinEntriesProvider.forReloadableLayer(
                output,
                MysticalAgriculture.NAME + " recipe generator",
                lookupProvider,
                lookupProvider,
                new RegistrySetBuilder().add(RecipeProvider.asBootstrap(RecipeJsonGenerator::new)),
                Set.of(MysticalAgriculture.MOD_ID)
        ));
        event.addProvider(output -> new BlockTagsJsonGenerator(output, lookupProvider));
        event.addProvider(output -> new ItemTagsJsonGenerator(output, lookupProvider));
    }
}
