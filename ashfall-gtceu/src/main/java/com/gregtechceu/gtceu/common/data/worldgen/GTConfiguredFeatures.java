package com.gregtechceu.gtceu.common.data.worldgen;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import com.gregtechceu.gtceu.common.worldgen.feature.FluidSproutFeature;
import com.gregtechceu.gtceu.common.worldgen.feature.StoneBlobFeature;

import net.minecraft.core.HolderGetter;
import net.minecraft.data.worldgen.BlockStateProviders;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.world.level.levelgen.feature.foliageplacers.MegaJungleFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.trunkplacers.ForkingTrunkPlacer;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

public class GTConfiguredFeatures {

    // spotless:off
    public static final ResourceKey<Feature> RUBBER_TREE = create("rubber_tree");
    public static final ResourceKey<Feature> RED_GRANITE_BLOB = create("red_granite_blob");
    public static final ResourceKey<Feature> MARBLE_BLOB = create("marble_blob");
    public static final ResourceKey<Feature> RAW_OIL_SPROUT = create("raw_oil_sprout");

    public static void bootstrap(BootstrapContext<Feature> ctx) {
        HolderGetter<BlockStateProvider> stateProviders = ctx.lookup(Registries.BLOCK_STATE_PROVIDER);

        ctx.register(RUBBER_TREE, new TreeFeature.Builder(
                BlockStateProvider.of(GTBlocks.RUBBER_LOG.get().changeNatural(GTBlocks.RUBBER_LOG.getDefaultState(), true)),
                new ForkingTrunkPlacer(5, 1, 3),
                BlockStateProvider.of(GTBlocks.RUBBER_LEAVES.get()),
                new MegaJungleFoliagePlacer(ConstantInt.of(1), UniformInt.of(0, 1), 1),
                new TwoLayersFeatureSize(1, 0, 2),
                stateProviders.getOrThrow(BlockStateProviders.SOIL_BENEATH_TREE)
        ).ignoreVines().build());

        ctx.register(RED_GRANITE_BLOB, new StoneBlobFeature(
                BlockReplacement.replace(new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES), GTBlocks.RED_GRANITE.getDefaultState()),
                UniformInt.of(20, 30)));
        ctx.register(MARBLE_BLOB, new StoneBlobFeature(
                BlockReplacement.replace(new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES), GTBlocks.MARBLE.getDefaultState()),
                UniformInt.of(20, 30)));

        ctx.register(RAW_OIL_SPROUT, new FluidSproutFeature(
                GTMaterials.RawOil.getFluid(),
                UniformInt.of(9, 13), UniformInt.of(6, 9),
                0.4f));
    }
    // spotless:on

    private static ResourceKey<Feature> create(String path) {
        return ResourceKey.create(Registries.FEATURE, GTCEu.id(path));
    }
}
