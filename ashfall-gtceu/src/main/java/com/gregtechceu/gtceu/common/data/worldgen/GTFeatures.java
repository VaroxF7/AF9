package com.gregtechceu.gtceu.common.data.worldgen;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.common.worldgen.feature.FluidSproutFeature;
import com.gregtechceu.gtceu.common.worldgen.feature.StoneBlobFeature;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.mojang.serialization.MapCodec;

public class GTFeatures {
    // spotless:off

    public static final DeferredRegister<MapCodec<? extends Feature>> FEATURES = DeferredRegister.create(Registries.FEATURE_TYPE, GTCEu.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<StoneBlobFeature>> STONE_BLOB = FEATURES.register("stone_blob", () -> StoneBlobFeature.CODEC);
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<FluidSproutFeature>> FLUID_SPROUT = FEATURES.register("fluid_sprout", () -> FluidSproutFeature.CODEC);

    // spotless:on

    public static void init(IEventBus modBus) {
        FEATURES.register(modBus);
    }
}
