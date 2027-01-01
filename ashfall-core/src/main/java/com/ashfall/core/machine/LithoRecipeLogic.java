package com.ashfall.core.machine;

import com.ashfall.core.litho.LithoMode;

import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;

/**
 * Recipe logic of the lithography machines: when a print finishes it rolls the break chance (see
 * {@link LithoMachine#finishPrint}); a broken print puts out the broken wafer instead.
 */
public class LithoRecipeLogic extends RecipeLogic {

    /** Takes the run back to the given progress (the total-computation hold; never forward). */
    public void holdProgress(int held) {
        if (held < progress) progress = Math.max(0, held);
    }

    @Override
    public void onRecipeFinish() {
        // decide before super.onRecipeFinish() puts out lastRecipe's outputs; the machine re-modifies the next run
        // from the original recipe (alwaysTryModifyRecipe), so the swap only affects this one
        GTRecipe finished = lastRecipe;
        if (finished != null) {
            LithoMode mode = LithoMode.of(finished.recipeType);
            if (mode != null) lastRecipe = ((LithoMachine) getRLMachine()).finishPrints(mode, finished);
        }
        super.onRecipeFinish();
    }
}
