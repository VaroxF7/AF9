package com.gregtechceu.gtceu.api.recipe.ingredient;

import com.gregtechceu.gtceu.data.recipe.GTIngredientTypes;

import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

import com.mojang.serialization.MapCodec;

import java.util.stream.Stream;

/** An ingredient which nothing matches. The game does not allow one without items otherwise. */
public record EmptyIngredient() implements ICustomIngredient {

    public static final MapCodec<EmptyIngredient> CODEC = MapCodec.unit(EmptyIngredient::new);

    @Override
    public boolean test(ItemStack stack) {
        return false;
    }

    @Override
    public Stream<Holder<Item>> items() {
        return Stream.empty();
    }

    @Override
    public boolean isSimple() {
        return true;
    }

    @Override
    public IngredientType<?> getType() {
        return GTIngredientTypes.EMPTY_INGREDIENT.get();
    }
}
