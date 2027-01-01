package com.ashfall.core.startup;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.gui.RecipeUIModifier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import brachy.modularui.api.drawable.Text;
import brachy.modularui.integration.recipeviewer.RecipeSlotRole;
import brachy.modularui.integration.recipeviewer.RecipeViewerSlotWidget;
import brachy.modularui.widgets.layout.Flow;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Lines of text under the recipes of a type in the recipe viewer. Common setup. */
public final class RecipeLines {

    private RecipeLines() {}

    /** One line, made from the recipe's data; {@code null} leaves it out. */
    public static void add(GTRecipeType type, Function<CompoundTag, @Nullable Component> line) {
        addFor(type, recipe -> line.apply(recipe.data));
    }

    /** One line, made from the whole recipe; {@code null} leaves it out. */
    public static void addFor(GTRecipeType type, Function<GTRecipe, @Nullable Component> line) {
        type.getUiLayout().getRecipeUIModifiers().add((recipe, widget) -> {
            Component text = line.apply(recipe);
            if (text != null) RecipeUIModifier.textLine(Text.of(text)).buildRecipeUI(recipe, widget);
        });
    }

    /** Items the recipe brings that are not among its outputs, in rows of seven slots (found by a search for them). */
    public static void addOutputs(GTRecipeType type, Function<GTRecipe, List<ItemStack>> items) {
        type.getUiLayout().getRecipeUIModifiers().add((recipe, widget) -> {
            List<ItemStack> all = items.apply(recipe);
            for (int from = 0; from < all.size(); from += 7) {
                var row = Flow.row().coverChildren();
                for (ItemStack stack : all.subList(from, Math.min(all.size(), from + 7))) {
                    row.child(RecipeViewerSlotWidget.create(ItemStack.class).value(stack).recipeSlotRole(RecipeSlotRole.OUTPUT));
                }
                widget.textComponents.child(row);
            }
        });
    }

    /** The same line under every recipe. */
    public static void add(GTRecipeType type, String langKey) {
        add(type, data -> Component.translatable(langKey));
    }

    /** Runs with a recipe type of the pack ({@code gtceu:<path>}), or logs that it is missing. */
    public static void with(String path, Consumer<GTRecipeType> action) {
        GTRecipeType type = AshfallMachines.recipeType(Identifier.fromNamespaceAndPath("gtceu", path));
        if (type == null) {
            AshfallCore.LOGGER.warn("Recipe type gtceu:{} not found", path);
        } else {
            action.accept(type);
        }
    }

    /** The name of the coil a recipe with this temperature needs at least, or {@code null}. */
    public static @Nullable Component coil(int temperature) {
        return coil("ashfall.recipe.fab_coil", temperature);
    }

    public static @Nullable Component coil(String langKey, int temperature) {
        var coil = com.gregtechceu.gtceu.api.block.ICoilType.getMinRequiredType(temperature);
        if (coil == null || coil.getMaterial() == null) return null;
        return Component.translatable(langKey,
                Component.translatable(coil.getMaterial().value().getUnlocalizedName()));
    }
}
