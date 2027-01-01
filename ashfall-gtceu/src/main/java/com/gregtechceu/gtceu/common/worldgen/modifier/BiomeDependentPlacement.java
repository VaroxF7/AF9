package com.gregtechceu.gtceu.common.worldgen.modifier;

import com.gregtechceu.gtceu.api.data.worldgen.BiomeWeightModifier;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;

import com.mojang.serialization.MapCodec;

import java.util.List;

public record BiomeDependentPlacement(List<BiomeWeightModifier> modifiers) implements PlacementFilter {

    public static final MapCodec<BiomeDependentPlacement> CODEC = BiomeWeightModifier.CODEC.listOf()
            .fieldOf("modifiers").xmap(BiomeDependentPlacement::new, BiomeDependentPlacement::modifiers);

    @Override
    public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos origin) {
        for (BiomeWeightModifier modifier : modifiers) {
            if (modifier.biomes.contains(context.level().getBiome(origin)) &&
                    modifier.addedWeight < 100 && random.nextInt(100) >= modifier.addedWeight) {
                return false;
            }
        }
        return true;
    }

    @Override
    public MapCodec<BiomeDependentPlacement> codec() {
        return CODEC;
    }
}
