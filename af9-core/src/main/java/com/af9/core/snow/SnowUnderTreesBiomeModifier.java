package com.af9.core.snow;

import com.af9.core.AF9Config;
import com.af9.core.compat.MergedMods;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;

/** Gives every biome cold enough for snow the feature that lays snow under its trees (data/af9/forge/biome_modifier/snow_under_trees.json). */
record SnowUnderTreesBiomeModifier(Holder<PlacedFeature> feature) implements BiomeModifier {

    static final Codec<SnowUnderTreesBiomeModifier> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(PlacedFeature.CODEC.fieldOf("feature").forGetter(SnowUnderTreesBiomeModifier::feature))
            .apply(instance, SnowUnderTreesBiomeModifier::new));

    @Override
    public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase != Phase.ADD || !AF9Config.SNOW_IN_NEW_CHUNKS.get() || !MergedMods.replaces(MergedMods.SNOW_UNDER_TREES)) return;
        var climate = builder.getClimateSettings();
        if (climate.hasPrecipitation() && climate.getTemperature() < 0.15F && !SnowUnderTrees.isExcluded(biome)) {
            builder.getGenerationSettings().addFeature(GenerationStep.Decoration.TOP_LAYER_MODIFICATION, feature);
        }
    }

    @Override
    public Codec<? extends BiomeModifier> codec() {
        return SnowUnderTrees.BIOME_MODIFIER.get();
    }
}
