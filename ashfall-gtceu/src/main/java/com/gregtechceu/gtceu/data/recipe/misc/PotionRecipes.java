package com.gregtechceu.gtceu.data.recipe.misc;

import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.fluid.potion.PotionFluidHelper;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.Collection;

import static com.gregtechceu.gtceu.api.GTValues.*;

/** Lets the brewery make every potion that a brewing stand can make, as a fluid. */
public final class PotionRecipes {

    private PotionRecipes() {}

    public static void init(Collection<RecipeHolder<?>> recipes, RecipeOutput provider) {
        for (RecipeHolder<?> holder : recipes) {
            if (!(holder.value() instanceof BrewingRecipe brewing)) continue;

            // splash and lingering potions are the same fluid, so only the normal bottles count
            PotionIngredient input = brewing.getInput();
            if (input.potions().isEmpty() || input.potions().get().potions().isEmpty() ||
                    input.ingredient().items().noneMatch(item -> item.value() == Items.POTION) ||
                    brewing.getOutput().item().value() != Items.POTION) {
                continue;
            }
            // a reagent which is a potion itself can't be told apart from others of its kind
            if (brewing.getReagent().potions().isPresent() || brewing.getReagent().ingredient().isEmpty()) continue;

            PotionContents output = brewing.getOutput().components().get(DataComponents.POTION_CONTENTS);
            if (output == null || output == PotionContents.EMPTY) continue;
            FluidStack toFluid = PotionFluidHelper.getFluidFromPotionContents(output, PotionFluidHelper.MB_PER_RECIPE);

            for (Holder<Potion> potion : input.potions().get().potions().get()) {
                String name = holder.id().identifier().toString() + "_from_" + potion.getRegisteredName();
                GTRecipeTypes.BREWING_RECIPES
                        .recipeBuilder("potion/" + name.replaceAll("[^0-9a-z_/.-]", "_"))
                        .inputItems(brewing.getReagent().ingredient())
                        .inputFluids(PotionFluidHelper.getFluidFromPotion(potion, PotionFluidHelper.MB_PER_RECIPE))
                        .outputFluids(toFluid)
                        .duration(400)
                        .EUt(VHA[MV])
                        .save(provider);
            }
        }
    }
}
