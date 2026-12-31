package com.gregtechceu.gtceu.integration.recipeviewer;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.integration.recipeviewer.jei.GTJEIPlugin;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import com.mojang.datafixers.util.Either;
import mezz.jei.api.gui.drawable.IDrawable;
import org.jetbrains.annotations.Nullable;

// Generic recipe viewer category icon
public class CategoryIcon {

    private @Nullable Object wrappedValue;
    private Either<Identifier, ItemStack> texture;

    public CategoryIcon(Identifier texture) {
        if (!GTCEu.isClientSide()) return;
        this.texture = Either.left(texture);
    }

    public CategoryIcon(ItemStack stack) {
        if (!GTCEu.isClientSide()) return;
        this.texture = Either.right(stack);
    }

    public Object get() {
        if (wrappedValue != null) return wrappedValue;
        if (GTCEu.Mods.isJEILoaded()) {
            wrappedValue = texture.map(JeiCallWrapper::getRenderable, JeiCallWrapper::getRenderable);
        }
        return wrappedValue;
    }


    private static class JeiCallWrapper {

        public static IDrawable getRenderable(Identifier location) {
            return GTJEIPlugin.getRuntime().getJeiHelpers().getGuiHelper().drawableBuilder(location, 0, 0, 16, 16)
                    .setTextureSize(16, 16).build();
        }

        public static IDrawable getRenderable(ItemStack stack) {
            return GTJEIPlugin.getRuntime().getJeiHelpers().getGuiHelper().createDrawableItemStack(stack);
        }
    }
}
