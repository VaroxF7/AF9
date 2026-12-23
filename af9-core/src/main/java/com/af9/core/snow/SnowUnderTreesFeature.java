package com.af9.core.snow;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** The snow under the trees of a new chunk, after every other feature ({@link SnowUnderTrees}). */
final class SnowUnderTreesFeature extends Feature<NoneFeatureConfiguration> {

    SnowUnderTreesFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        BlockPos corner = context.origin();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                BlockPos pos = SnowUnderTrees.groundUnderLeaves(context.level(), corner.getX() + x, corner.getZ() + z);
                if (pos != null) SnowUnderTrees.placeSnow(context.level(), pos);
            }
        }
        return true;
    }
}
