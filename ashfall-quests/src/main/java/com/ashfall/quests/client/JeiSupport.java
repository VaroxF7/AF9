package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;

/** Found and loaded by JEI itself, so the JEI classes are only touched when JEI is installed. */
@JeiPlugin
public final class JeiSupport implements IModPlugin {

    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "quest_book");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        RecipeViewerBridge.setViewer((stack, uses) -> runtime.getRecipesGui().show(
                runtime.getJeiHelpers().getFocusFactory().createFocus(
                        uses ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT,
                        VanillaTypes.ITEM_STACK, stack.copyWithCount(1))));
    }

    @Override
    public void onRuntimeUnavailable() {
        RecipeViewerBridge.setViewer(null);
    }
}
