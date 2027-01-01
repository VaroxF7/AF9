package com.ashfall.core.check;

import com.ashfall.core.AshfallCore;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Opens recipe viewer pages for {@link Look}. */
@JeiPlugin
public final class LookJei implements IModPlugin {

    private static IJeiRuntime runtime;

    @Override
    public Identifier getPluginUid() {
        return AshfallCore.id("look");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime now) {
        runtime = now;
    }

    /** The first page of this recipe type. */
    static void show(String type) {
        var found = runtime.getRecipeManager().createRecipeCategoryLookup().get()
                .filter(category -> category.getRecipeType().getUid().getPath().equals(type)).findFirst();
        ServerCheck.LOGGER.info("recipe page {}: {}", type, found.isPresent());
        found.ifPresent(category -> runtime.getRecipesGui().showTypes(List.of(category.getRecipeType())));
    }
}
