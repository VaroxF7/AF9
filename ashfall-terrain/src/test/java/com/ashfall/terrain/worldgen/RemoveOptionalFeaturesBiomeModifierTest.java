package com.ashfall.terrain.worldgen;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo.BiomeInfo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RemoveOptionalFeaturesBiomeModifierTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void decodesWithoutTerrainslabsRegisteredInPlacedFeatures() throws Exception {
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        biomes.bindTags(Map.of(BiomeTags.IS_OVERWORLD, List.of()));
        biomes.freeze();
        MappedRegistry<PlacedFeature> emptyPlacedFeatures =
                new MappedRegistry<>(Registries.PLACED_FEATURE, Lifecycle.stable(), false);
        emptyPlacedFeatures.freeze();

        HolderLookup.Provider lookup = HolderLookup.Provider.create(
                Stream.of(biomes, emptyPlacedFeatures));
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, lookup);

        try (InputStream stream = getClass().getResourceAsStream(
                "/data/ashfall_terrain/neoforge/biome_modifier/no_terrain_slabs_mod_feature.json")) {
            assertNotNull(stream, "no_terrain_slabs_mod_feature.json resource must exist");
            JsonElement json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            RemoveOptionalFeaturesBiomeModifier modifier =
                    RemoveOptionalFeaturesBiomeModifier.CODEC.codec().parse(ops, json).getOrThrow(AssertionError::new);
            assertEquals(
                    Set.of(Identifier.fromNamespaceAndPath("terrainslabs", "slab_feature_placed")),
                    modifier.features());
            assertEquals(Set.of(Decoration.TOP_LAYER_MODIFICATION), modifier.steps());
        }
    }

    @Test
    void removesMatchingFeatureKeyOnlyDuringRemovePhase() {
        ResourceKey<PlacedFeature> targetKey = ResourceKey.create(
                Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("terrainslabs", "slab_feature_placed"));
        ResourceKey<PlacedFeature> keepKey = ResourceKey.create(
                Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("minecraft", "freeze_top_layer"));

        MappedRegistry<PlacedFeature> features =
                new MappedRegistry<>(Registries.PLACED_FEATURE, Lifecycle.stable(), false);
        Holder.Reference<PlacedFeature> targetHolder = features.register(
                targetKey, new PlacedFeature(Holder.direct(null), List.of()), RegistrationInfo.BUILT_IN);
        Holder.Reference<PlacedFeature> keepHolder = features.register(
                keepKey, new PlacedFeature(Holder.direct(null), List.of()), RegistrationInfo.BUILT_IN);

        Biome biome = new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(0.5f)
                .downfall(0.5f)
                .specialEffects(new BiomeSpecialEffects.Builder()
                        .waterColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(new BiomeGenerationSettings.PlainBuilder()
                        .addFeature(Decoration.TOP_LAYER_MODIFICATION, targetHolder)
                        .addFeature(Decoration.TOP_LAYER_MODIFICATION, keepHolder)
                        .build())
                .build();
        Holder<Biome> biomeHolder = Holder.direct(biome);

        RemoveOptionalFeaturesBiomeModifier modifier = new RemoveOptionalFeaturesBiomeModifier(
                HolderSet.direct(biomeHolder),
                Set.of(targetKey.identifier()),
                Set.of(Decoration.TOP_LAYER_MODIFICATION));

        BiomeInfo.Builder builder = BiomeInfo.Builder.copyOf(Biomes.PLAINS, biome.modifiableBiomeInfo().getOriginalBiomeInfo());

        modifier.modify(RegistryAccess.EMPTY, biomeHolder, BiomeModifier.Phase.ADD, builder);
        assertEquals(2, builder.getGenerationSettings().getFeatures(Decoration.TOP_LAYER_MODIFICATION).size());

        modifier.modify(RegistryAccess.EMPTY, biomeHolder, BiomeModifier.Phase.REMOVE, builder);
        List<Holder<PlacedFeature>> remaining =
                builder.getGenerationSettings().getFeatures(Decoration.TOP_LAYER_MODIFICATION);
        assertEquals(1, remaining.size());
        assertTrue(remaining.contains(keepHolder));
    }
}
