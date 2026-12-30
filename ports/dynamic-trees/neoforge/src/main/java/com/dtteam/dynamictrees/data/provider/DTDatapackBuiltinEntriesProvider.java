package com.dtteam.dynamictrees.data.provider;

import com.dtteam.dynamictrees.registry.DTRegistries;
import com.dtteam.dynamictrees.worldgen.feature.CaveRootedTreeFeature;
import com.dtteam.dynamictrees.worldgen.feature.CaveRootedTreePlacement;
import com.dtteam.dynamictrees.worldgen.feature.DynamicTreeFeature;
import com.dtteam.dynamictrees.worldgen.structure.VillageTreeReplacement;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class DTDatapackBuiltinEntriesProvider {

    private DTDatapackBuiltinEntriesProvider() {}

    public static DatapackBuiltinEntriesProvider create(PackOutput output, CompletableFuture<HolderLookup.Provider> registries, Set<String> modIds) {
        return DatapackBuiltinEntriesProvider.forWorldLayer(output, "DT Builtin Datapack Entries", registries, getBuilder(), modIds);
    }

    private static RegistrySetBuilder getBuilder() {
        return new RegistrySetBuilder()
                .add(Registries.FEATURE, DTDatapackBuiltinEntriesProvider::bootstrapFeatures)
                .add(Registries.PLACED_FEATURE, DTDatapackBuiltinEntriesProvider::bootstrapPlacedFeatures);
    }

    private static void bootstrapTemplatePools(HolderLookup.Provider vanillaProvider, BootstrapContext<StructureTemplatePool> context) {
        VillageTreeReplacement.replaceTreesFromVanillaVillages(vanillaProvider, context);
    }

    private static void bootstrapFeatures(BootstrapContext<Feature> context) {
        context.register(DTRegistries.DYNAMIC_TREE_CONFIGURED_FEATURE, DynamicTreeFeature.INSTANCE);
        context.register(DTRegistries.CAVE_ROOTED_TREE_CONFIGURED_FEATURE, CaveRootedTreeFeature.INSTANCE);
    }

    private static void bootstrapPlacedFeatures(BootstrapContext<PlacedFeature> context) {
        var features = context.lookup(Registries.FEATURE);

        context.register(DTRegistries.DYNAMIC_TREE_PLACED_FEATURE,
                new PlacedFeature(features.getOrThrow(DTRegistries.DYNAMIC_TREE_CONFIGURED_FEATURE), List.of()));
        context.register(DTRegistries.CAVE_ROOTED_TREE_PLACED_FEATURE,
                new PlacedFeature(features.getOrThrow(DTRegistries.CAVE_ROOTED_TREE_CONFIGURED_FEATURE), List.of(
                        CaveRootedTreePlacement.INSTANCE, PlacementUtils.RANGE_BOTTOM_TO_MAX_TERRAIN_HEIGHT,
                        EnvironmentScanPlacement.scanningFor(Direction.UP, BlockPredicate.solid(), BlockPredicate.ONLY_IN_AIR_PREDICATE, 12),
                        BiomeFilter.biome())));
    }
}
