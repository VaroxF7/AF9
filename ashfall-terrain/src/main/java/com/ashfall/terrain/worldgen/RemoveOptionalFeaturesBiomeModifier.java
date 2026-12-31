package com.ashfall.terrain.worldgen;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraftforge.common.world.BiomeGenerationSettingsBuilder;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo.BiomeInfo.Builder;
import com.ashfall.terrain.TerraMod;

/**
 * Biome modifier that removes placed features by {@link ResourceLocation} without creating
 * registry references, so optional mod features (like {@code terrainslabs:slab_feature_placed})
 * can be stripped cleanly without crashing when the target mod is not installed.
 */
public record RemoveOptionalFeaturesBiomeModifier(
        HolderSet<Biome> biomes,
        Set<ResourceLocation> features,
        Set<Decoration> steps) implements BiomeModifier {

    public static final Codec<RemoveOptionalFeaturesBiomeModifier> CODEC = RecordCodecBuilder.create(builder ->
            builder.group(
                    Biome.LIST_CODEC.fieldOf("biomes").forGetter(RemoveOptionalFeaturesBiomeModifier::biomes),
                    new ExtraCodecs.EitherCodec<>(ResourceLocation.CODEC.listOf(), ResourceLocation.CODEC)
                            .<Set<ResourceLocation>>xmap(
                                    either -> either.map(Set::copyOf, Set::of),
                                    set -> set.size() == 1
                                            ? Either.right(set.iterator().next())
                                            : Either.left(List.copyOf(set)))
                            .fieldOf("features")
                            .forGetter(RemoveOptionalFeaturesBiomeModifier::features),
                    new ExtraCodecs.EitherCodec<>(Decoration.CODEC.listOf(), Decoration.CODEC)
                            .<Set<Decoration>>xmap(
                                    either -> either.map(Set::copyOf, Set::of),
                                    set -> set.size() == 1
                                            ? Either.right(set.iterator().next())
                                            : Either.left(List.copyOf(set)))
                            .optionalFieldOf("steps", EnumSet.allOf(Decoration.class))
                            .forGetter(RemoveOptionalFeaturesBiomeModifier::steps))
                    .apply(builder, RemoveOptionalFeaturesBiomeModifier::new));

    @Override
    public void modify(Holder<Biome> biome, Phase phase, Builder builder) {
        if (phase != Phase.REMOVE || !this.biomes.contains(biome)) {
            return;
        }
        BiomeGenerationSettingsBuilder generationSettings = builder.getGenerationSettings();
        for (Decoration step : this.steps) {
            generationSettings.getFeatures(step).removeIf(holder ->
                    holder.unwrapKey().map(key -> this.features.contains(key.location())).orElse(false));
        }
    }

    @Override
    public Codec<? extends BiomeModifier> codec() {
        return TerraMod.REMOVE_OPTIONAL_FEATURES_MODIFIER.get();
    }
}
