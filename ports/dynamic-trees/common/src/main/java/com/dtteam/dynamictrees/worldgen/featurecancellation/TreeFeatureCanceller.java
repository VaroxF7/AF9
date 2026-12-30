package com.dtteam.dynamictrees.worldgen.featurecancellation;

import com.dtteam.dynamictrees.api.worldgen.BiomePropertySelectors;
import com.dtteam.dynamictrees.api.worldgen.FeatureCanceller;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.RandomSelectorFeature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public class TreeFeatureCanceller<T extends Feature> extends FeatureCanceller {

    private final Class<T> treeFeatureClass;

    public TreeFeatureCanceller(final Identifier registryName, Class<T> treeFeatureClass) {
        super(registryName);
        this.treeFeatureClass = treeFeatureClass;
    }

    @Override
    public boolean shouldCancel(Feature configuredFeature, BiomePropertySelectors.NormalFeatureCancellation featureCancellations) {
        if (configuredFeature instanceof RandomSelectorFeature randomSelector) {
            return this.doesContainTrees(randomSelector, featureCancellations);
        } else if (this.treeFeatureClass.isInstance(configuredFeature)) {
            final Identifier featureRegistryName = BuiltInRegistries.FEATURE_TYPE.getKey(configuredFeature.codec());
            if (featureRegistryName != null) {
                return featureCancellations.shouldCancelNamespace(featureRegistryName.getNamespace());
            }
        }
        return false;
    }

    private boolean doesContainTrees(RandomSelectorFeature randomSelector, BiomePropertySelectors.NormalFeatureCancellation featureCancellations) {
        for (WeightedPlacedFeature weighted : randomSelector.features()) {
            final PlacedFeature placedFeature = weighted.feature().value();
            Feature subFeature = placedFeature.getFeatures()
                    .findFirst().map(Holder::value).orElse(null);
            if (subFeature == null) continue;
            final Identifier featureRegistryName = BuiltInRegistries.FEATURE_TYPE.getKey(subFeature.codec());
            if (this.treeFeatureClass.isInstance(subFeature) && featureRegistryName != null &&
                    featureCancellations.shouldCancelNamespace(featureRegistryName.getNamespace())) {
                return true;
            }
        }
        return false;
    }

}
