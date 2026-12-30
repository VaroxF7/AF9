package com.dtteam.dynamictrees.worldgen.featurecancellation;

import com.dtteam.dynamictrees.api.worldgen.BiomePropertySelectors;
import com.dtteam.dynamictrees.api.worldgen.FeatureCanceller;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * This class is an alternate version of {@link TreeFeatureCanceller} specifically made for cancelling fungus features.
 * It cancels any features that extend the given feature class.
 *
 * @param <T> A {@link Feature} which should be cancelled.
 * @author Harley O'Connor
 */
public class FungusFeatureCanceller<T extends Feature> extends FeatureCanceller {
    private final Class<T> fungusFeatureClass;

    public FungusFeatureCanceller(final Identifier registryName, final Class<T> fungusFeatureClass) {
        super(registryName);
        this.fungusFeatureClass = fungusFeatureClass;
    }

    @Override
    public boolean shouldCancel(Feature configuredFeature, BiomePropertySelectors.NormalFeatureCancellation featureCancellations) {
        final Identifier featureRegistryName = BuiltInRegistries.FEATURE_TYPE.getKey(configuredFeature.codec());

        return featureRegistryName != null && this.fungusFeatureClass.isInstance(configuredFeature) &&
                featureCancellations.shouldCancelNamespace(featureRegistryName.getNamespace());
    }
}
