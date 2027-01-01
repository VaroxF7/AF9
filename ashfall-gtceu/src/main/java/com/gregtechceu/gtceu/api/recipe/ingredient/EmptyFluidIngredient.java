package com.gregtechceu.gtceu.api.recipe.ingredient;

import com.gregtechceu.gtceu.data.recipe.GTIngredientTypes;

import net.minecraft.core.Holder;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.fluids.crafting.FluidIngredientType;

import com.mojang.serialization.MapCodec;

import java.util.stream.Stream;

/** A fluid ingredient which nothing matches. */
public final class EmptyFluidIngredient extends FluidIngredient {

    public static final EmptyFluidIngredient INSTANCE = new EmptyFluidIngredient();
    public static final MapCodec<EmptyFluidIngredient> CODEC = MapCodec.unit(INSTANCE);

    private EmptyFluidIngredient() {}

    @Override
    public boolean test(FluidStack stack) {
        return false;
    }

    @Override
    protected Stream<Holder<Fluid>> generateFluids() {
        return Stream.empty();
    }

    @Override
    public boolean isSimple() {
        return true;
    }

    @Override
    public FluidIngredientType<?> getType() {
        return GTIngredientTypes.EMPTY_FLUID_INGREDIENT.get();
    }

    @Override
    public int hashCode() {
        return EmptyFluidIngredient.class.hashCode();
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof EmptyFluidIngredient;
    }
}
