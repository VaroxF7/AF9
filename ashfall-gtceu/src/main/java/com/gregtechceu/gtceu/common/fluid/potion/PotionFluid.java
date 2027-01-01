package com.gregtechceu.gtceu.common.fluid.potion;

import net.minecraft.network.chat.Component;
import com.gregtechceu.gtceu.common.data.GTFluids;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * The fluid form of all potions, the kind of potion is stored in the fluid stack. It can't be placed in the world.
 */
public class PotionFluid extends BaseFlowingFluid {

    private static final String NAME_PREFIX = Items.POTION.getDescriptionId() + ".effect.";

    public PotionFluid(Fluid.Properties properties, @Nullable Supplier<? extends LiquidBlock> block) {
        super(properties, block);
    }

    public static FluidStack of(int amount, @NotNull Holder<Potion> potion) {
        return of(amount, new PotionContents(potion));
    }

    public static FluidStack of(int amount, @NotNull PotionContents potion) {
        FluidStack fluidStack = new FluidStack(GTFluids.POTION.get(), amount);
        fluidStack.set(DataComponents.POTION_CONTENTS, potion);
        return fluidStack;
    }

    @Override
    public @NotNull String getDescriptionId(FluidStack stack) {
        return NAME_PREFIX + stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                .potion().map(potion -> potion.value().name()).orElse("empty");
    }

    @Override
    public @NotNull Component getDescription(FluidStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getName(NAME_PREFIX);
    }
}
