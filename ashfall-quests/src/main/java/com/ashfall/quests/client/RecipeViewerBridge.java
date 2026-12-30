package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/**
 * Optional, zero-hard-dependency reflective bridge to JEI (26.4.1) or EMI (when available)
 * for viewing recipes ({@code R}) or uses ({@code U}) of quest task/reward items.
 */
public final class RecipeViewerBridge {

    private static volatile Object jeiRuntime;

    private RecipeViewerBridge() {
    }

    /**
     * Called by an optional JEI plugin entrypoint when JEI initializes, or probed reflectively.
     */
    public static void setJeiRuntime(Object runtime) {
        jeiRuntime = runtime;
    }

    public static boolean isAvailable() {
        return jeiRuntime != null || isClassPresent("dev.emi.emi.api.EmiApi") || isClassPresent("mezz.jei.api.runtime.IJeiRuntime");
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
        if (tryJei(stack, usesInsteadOfRecipes)) {
            return true;
        }
        return tryEmi(stack, usesInsteadOfRecipes);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean tryJei(ItemStack stack, boolean uses) {
        Object runtime = jeiRuntime;
        if (runtime == null) {
            return false;
        }
        try {
            Class<?> focusRoleCls = Class.forName("mezz.jei.api.recipe.RecipeIngredientRole");
            Object role = Enum.valueOf((Class<? extends Enum>) focusRoleCls, uses ? "INPUT" : "OUTPUT");
            Class<?> vanillaTypesCls = Class.forName("mezz.jei.api.constants.VanillaTypes");
            Object itemStackType = vanillaTypesCls.getField("ITEM_STACK").get(null);

            Object jeiHelpers = runtime.getClass().getMethod("getJeiHelpers").invoke(runtime);
            Object focusFactory = jeiHelpers.getClass().getMethod("getFocusFactory").invoke(jeiHelpers);
            Method createFocus = focusFactory.getClass().getMethod(
                    "createFocus", focusRoleCls, Class.forName("mezz.jei.api.ingredients.IIngredientType"), Object.class);
            Object focus = createFocus.invoke(focusFactory, role, itemStackType, stack);

            Object recipesGui = runtime.getClass().getMethod("getRecipesGui").invoke(runtime);
            Method show = recipesGui.getClass().getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus"));
            show.invoke(recipesGui, focus);
            return true;
        } catch (ReflectiveOperationException e) {
            AshfallQuests.LOGGER.debug("JEI recipe lookup unavailable: {}", e.getMessage());
            return false;
        }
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

    private static boolean isClassPresent(String fqcn) {
        try {
            Class.forName(fqcn, false, RecipeViewerBridge.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
