package com.dtteam.dynamictreesplus.worldgen.canceller;

import com.dtteam.dynamictrees.api.worldgen.BiomePropertySelectors;
import com.dtteam.dynamictrees.api.worldgen.FeatureCanceller;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.levelgen.feature.BlockColumnFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.VegetationPatchFeature;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;

/**
 * This class cancels any {@link VegetationPatchFeature} or {@link BlockColumnFeature} that has a block that extends the cactus block class given (by default
 * {@link CactusBlock}).
 *
 * @author Harley O'Connor
 */
public class CactusFeatureCanceller<T extends Block> extends FeatureCanceller {

    private static final RandomSource PLACEHOLDER_RANDOM = RandomSource.create(0L);

    private final Class<T> cactusBlockClass;

    public CactusFeatureCanceller(final Identifier registryName, Class<T> cactusBlockClass) {
        super(registryName);
        this.cactusBlockClass = cactusBlockClass;
    }

    @Override
    public boolean shouldCancel(Feature configuredFeature, BiomePropertySelectors.NormalFeatureCancellation featureCancellations) {
        Identifier featureResLoc = BuiltInRegistries.FEATURE_TYPE.getKey(configuredFeature.codec());
        if (featureResLoc == null)
            return false;

        Feature feature = configuredFeature;
        if (feature instanceof VegetationPatchFeature patch) {
            feature = patch.getSubFeatures().findFirst().map(Holder::value).orElse(feature);
        }

        if (!(feature instanceof BlockColumnFeature column) || !featureCancellations.shouldCancelNamespace(featureResLoc.getNamespace())) {
            return false;
        }

        for (BlockColumnFeature.Layer layer : column.layers()) {
            if (layer.state().value() instanceof SimpleStateProvider ssp &&
                    this.cactusBlockClass.isInstance(ssp.getState(null, PLACEHOLDER_RANDOM, BlockPos.ZERO).getBlock())) {
                return true;
            }
        }

        return false;
    }
}
