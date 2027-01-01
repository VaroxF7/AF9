package com.ashfall.quests.client;

import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/** Shows recipes ({@code R}) or uses ({@code U}) of an item in JEI or EMI. Neither is needed to run the mod. */
public final class RecipeViewerBridge {

    /** A recipe viewer that registered itself; see {@link JeiSupport}. */
    @FunctionalInterface
    interface Viewer {
        void show(ItemStack stack, boolean uses);
    }

    private static volatile Viewer viewer;

    private RecipeViewerBridge() {
    }

    static void setViewer(Viewer newViewer) {
        viewer = newViewer;
    }

    /**
     * Opens recipes (outputs) or uses (inputs) for {@code stack} in JEI or EMI if installed.
     *
     * @return true if a recipe viewer handled the lookup
     */
    public static boolean showRecipes(ItemStack stack, boolean usesInsteadOfRecipes) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Viewer current = viewer;
        if (current != null) {
            current.show(stack, usesInsteadOfRecipes);
            return true;
        }
        return tryEmi(stack, usesInsteadOfRecipes);
    }

    private static boolean tryEmi(ItemStack stack, boolean uses) {
        try {
            Class<?> emiStackCls = Class.forName("dev.emi.emi.api.stack.EmiStack");
            Method ofItem = emiStackCls.getMethod("of", ItemStack.class);
            Object emiStack = ofItem.invoke(null, stack);

            Class<?> emiApiCls = Class.forName("dev.emi.emi.api.EmiApi");
            Class<?> emiIngredientCls = Class.forName("dev.emi.emi.api.stack.EmiIngredient");
            Method display = emiApiCls.getMethod(uses ? "displayUses" : "displayRecipes", emiIngredientCls);
            display.invoke(null, emiStack);
            return true;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
