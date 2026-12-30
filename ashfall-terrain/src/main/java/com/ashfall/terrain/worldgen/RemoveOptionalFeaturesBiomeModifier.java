package com.ashfall.terrain.worldgen;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.neoforged.neoforge.common.world.BiomeGenerationSettingsBuilder;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo.BiomeInfo.Builder;

import com.ashfall.terrain.AshfallTerrainMod;

/**
 * NeoForge BiomeModifier that removes placed features by {@link Identifier} without creating
 * registry references, so optional mod features (like {@code terrainslabs:slab_feature_placed})
 * can be stripped cleanly without crashing when the target mod is not installed.
 */
public record RemoveOptionalFeaturesBiomeModifier(
        HolderSet<Biome> biomes,
        Set<Identifier> features,
        Set<Decoration> steps) implements BiomeModifier {

    public static final MapCodec<RemoveOptionalFeaturesBiomeModifier> CODEC = RecordCodecBuilder.mapCodec(builder ->
            builder.group(
                    Biome.LIST_CODEC.fieldOf("biomes").forGetter(RemoveOptionalFeaturesBiomeModifier::biomes),
                    Codec.either(Identifier.CODEC.listOf(), Identifier.CODEC)
                            .<Set<Identifier>>xmap(
                                    either -> either.map(Set::copyOf, Set::of),
                                    set -> set.size() == 1
                                            ? Either.right(set.iterator().next())
                                            : Either.left(List.copyOf(set)))
                            .fieldOf("features")
                            .forGetter(RemoveOptionalFeaturesBiomeModifier::features),
                    Codec.either(Decoration.CODEC.listOf(), Decoration.CODEC)
                            .<Set<Decoration>>xmap(
                                    either -> either.map(Set::copyOf, Set::of),
                                    set -> set.size() == 1
                                            ? Either.right(set.iterator().next())
                                            : Either.left(List.copyOf(set)))
                            .optionalFieldOf("steps", EnumSet.allOf(Decoration.class))
                            .forGetter(RemoveOptionalFeaturesBiomeModifier::steps))
                    .apply(builder, RemoveOptionalFeaturesBiomeModifier::new));

    @Override
    public void modify(RegistryAccess registries, Holder<Biome> biome, Phase phase, Builder builder) {
        if (phase != Phase.REMOVE || !this.biomes.contains(biome)) {
            return;
        }
        BiomeGenerationSettingsBuilder generationSettings = builder.getGenerationSettings();
        for (Decoration step : this.steps) {
            generationSettings.getFeatures(step).removeIf(holder ->
                    holder.unwrapKey().map(key -> this.features.contains(key.identifier())).orElse(false));
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return AshfallTerrainMod.REMOVE_OPTIONAL_FEATURES_MODIFIER.get();
    }
}
