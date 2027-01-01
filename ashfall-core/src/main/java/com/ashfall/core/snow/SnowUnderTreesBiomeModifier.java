package com.ashfall.core.snow;

import com.ashfall.core.AshfallConfig;
import com.ashfall.core.compat.MergedMods;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

/** Gives every biome cold enough for snow the feature that lays snow under its trees (data/ashfall/neoforge/biome_modifier/snow_under_trees.json). */
record SnowUnderTreesBiomeModifier(Holder<PlacedFeature> feature) implements BiomeModifier {

    static final MapCodec<SnowUnderTreesBiomeModifier> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(PlacedFeature.CODEC.fieldOf("feature").forGetter(SnowUnderTreesBiomeModifier::feature))
            .apply(instance, SnowUnderTreesBiomeModifier::new));

    @Override
    public void modify(RegistryAccess registries, Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase != Phase.ADD || !AshfallConfig.SNOW_IN_NEW_CHUNKS.get() || !MergedMods.replaces(MergedMods.SNOW_UNDER_TREES)) return;
        var climate = builder.getClimateSettings();
        if (climate.hasPrecipitation() && climate.getTemperature() < 0.15F && !SnowUnderTrees.isExcluded(biome)) {
            builder.getGenerationSettings().addFeature(GenerationStep.Decoration.TOP_LAYER_MODIFICATION, feature);
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return SnowUnderTrees.BIOME_MODIFIER.get();
    }
}
