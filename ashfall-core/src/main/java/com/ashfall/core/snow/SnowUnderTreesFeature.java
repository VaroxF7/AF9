package com.ashfall.core.snow;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/** The snow under the trees of a new chunk, after every other feature ({@link SnowUnderTrees}). */
record SnowUnderTreesFeature() implements Feature {

    static final MapCodec<SnowUnderTreesFeature> CODEC = MapCodec.unit(new SnowUnderTreesFeature());

    @Override
    public MapCodec<SnowUnderTreesFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos corner) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                BlockPos pos = SnowUnderTrees.groundUnderLeaves(level, corner.getX() + x, corner.getZ() + z);
                if (pos != null) SnowUnderTrees.placeSnow(level, pos);
            }
        }
        return true;
    }
}
