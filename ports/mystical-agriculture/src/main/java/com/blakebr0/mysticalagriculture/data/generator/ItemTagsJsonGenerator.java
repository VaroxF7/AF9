package com.blakebr0.mysticalagriculture.data.generator;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.api.MysticalAgricultureTags;
import com.blakebr0.mysticalagriculture.registry.CropRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.ItemTagsProvider;

import java.util.concurrent.CompletableFuture;

public class ItemTagsJsonGenerator extends ItemTagsProvider {
    public ItemTagsJsonGenerator(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup) {
        super(output, lookup);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        for (var crop : CropRegistry.getInstance().getCrops()) {
            this.tag(MysticalAgricultureTags.Items.ESSENCES).add(crop.getEssenceItem().builtInRegistryHolder().key());
            this.tag(MysticalAgricultureTags.Items.SEEDS).add(crop.getSeedsItem().builtInRegistryHolder().key());
        }
    }

    @Override
    public String getName() {
        return MysticalAgriculture.NAME + " item tags generator";
    }
}
