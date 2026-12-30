package com.dtteam.dynamictrees.worldgen.featurecancellation;

import com.dtteam.dynamictrees.api.worldgen.BiomePropertySelectors;
import com.dtteam.dynamictrees.api.worldgen.FeatureCanceller;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.RandomBooleanSelectorFeature;
import net.minecraft.world.level.levelgen.feature.RandomSelectorFeature;

import java.util.stream.Stream;

public class MushroomFeatureCanceller<T extends Feature> extends FeatureCanceller {
    private final Class<T> mushroomFeatureClass;

    public MushroomFeatureCanceller(final Identifier registryName, final Class<T> mushroomFeatureClass) {
        super(registryName);
        this.mushroomFeatureClass = mushroomFeatureClass;
    }

    @Override
    public boolean shouldCancel(final Feature configuredFeature, final BiomePropertySelectors.NormalFeatureCancellation featureCancellations) {
        final Identifier featureRegistryName = BuiltInRegistries.FEATURE_TYPE.getKey(configuredFeature.codec());

        if (featureRegistryName == null) {
            return false;
        }

        if (!(configuredFeature instanceof RandomSelectorFeature) && !(configuredFeature instanceof RandomBooleanSelectorFeature)) {
            return this.mushroomFeatureClass.isInstance(configuredFeature) &&
                    featureCancellations.shouldCancelNamespace(featureRegistryName.getNamespace());
        }

        return getSubFeatures(configuredFeature).anyMatch(this.mushroomFeatureClass::isInstance) &&
                featureCancellations.shouldCancelNamespace(featureRegistryName.getNamespace());
    }

    private Stream<Feature> getSubFeatures(final Feature selectorFeature) {
        return selectorFeature.getSubFeatures().map(Holder::value);
    }
}
