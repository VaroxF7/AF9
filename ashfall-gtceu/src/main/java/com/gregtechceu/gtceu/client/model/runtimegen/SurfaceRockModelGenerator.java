package com.gregtechceu.gtceu.client.model.runtimegen;

import com.gregtechceu.gtceu.data.model.state.Variant;
import com.gregtechceu.gtceu.data.model.state.PropertyDispatch;
import com.gregtechceu.gtceu.data.model.state.MultiVariantGenerator;
import com.gregtechceu.gtceu.data.model.state.*;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.data.pack.GTDynamicResourcePack;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class SurfaceRockModelGenerator {

    private static final Set<SurfaceRockModelGenerator> MODELS = new HashSet<>();

    public static void reinitModels() {
        for (SurfaceRockModelGenerator model : MODELS) {
            Identifier blockId = BuiltInRegistries.BLOCK.getKey(model.block);
            Identifier modelId = blockId.withPrefix("block/");

            GTDynamicResourcePack.addBlockModel(blockId, new DelegatedModel(GTCEu.id("block/surface_rock")));
            GTDynamicResourcePack.addBlockState(MultiVariantGenerator.multiVariant(model.block, Variant.model(modelId))
                    .with(PropertyDispatch.of(BlockStateProperties.FACING, facing -> switch (facing) {
                        case DOWN -> Variant.variant();
                        case UP -> Variant.variant().withRotation(180, 0, 0);
                        case NORTH -> Variant.variant().withRotation(0, 90, 0);
                        case SOUTH -> Variant.variant().withRotation(0, 270, 0);
                        case WEST -> Variant.variant().withRotation(270, 0, 0);
                        case EAST -> Variant.variant().withRotation(90, 0, 0);
                    })));
            GTDynamicResourcePack.addItemModel(blockId, new DelegatedModel(modelId));
        }
    }

    private final Block block;

    protected SurfaceRockModelGenerator(Block block) {
        this.block = block;
    }

    public static void add(Block block) {
        MODELS.add(new SurfaceRockModelGenerator(block));
    }
}
