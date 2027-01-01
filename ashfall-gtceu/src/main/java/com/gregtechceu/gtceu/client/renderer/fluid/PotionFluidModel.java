package com.gregtechceu.gtceu.client.renderer.fluid;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.TypedInstance;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.fluid.FluidTintSource;

/**
 * The look of {@link com.gregtechceu.gtceu.common.fluid.potion.PotionFluid}, colored like the potion in the stack.
 */
public final class PotionFluidModel {

    private PotionFluidModel() {}

    public static FluidModel.Unbaked create() {
        Material texture = new Material(GTCEu.id("block/fluids/fluid.potion"));
        return new FluidModel.Unbaked(texture, texture, null, Tint.INSTANCE);
    }

    private enum Tint implements FluidTintSource {

        INSTANCE;

        @Override
        public int color(FluidState state) {
            return ARGB.opaque(PotionContents.EMPTY.getColor());
        }

        @Override
        public int color(BlockState state) {
            return ARGB.opaque(PotionContents.EMPTY.getColor());
        }

        @Override
        public <T extends TypedInstance<Fluid> & DataComponentGetter> int colorAsStack(T stack) {
            return ARGB.opaque(stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getColor());
        }
    }
}
