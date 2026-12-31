package com.gregtechceu.gtceu.common.worldgen.modifier;

import com.gregtechceu.gtceu.config.ConfigHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;

import com.mojang.serialization.MapCodec;

public final class RubberTreeChancePlacement implements PlacementFilter {

    public static final RubberTreeChancePlacement INSTANCE = new RubberTreeChancePlacement();
    public static final MapCodec<RubberTreeChancePlacement> CODEC = MapCodec.unit(INSTANCE);

    private RubberTreeChancePlacement() {}

    @Override
    public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos origin) {
        return random.nextFloat() < ConfigHolder.INSTANCE.worldgen.rubberTreeSpawnChance;
    }

    @Override
    public MapCodec<RubberTreeChancePlacement> codec() {
        return CODEC;
    }
}
