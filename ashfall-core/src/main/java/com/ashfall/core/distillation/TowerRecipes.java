package com.ashfall.core.distillation;

import com.ashfall.core.common.Contents;
import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The recipes a Distillation Tower Module can be set to, and the ID the player finds each one by: the name of what it mainly makes
 * and a number, the recipe's place in the list of its type ("Naphtha 14"). The list of a type is its recipes in the order of their
 * ids. The server writes the number into the recipe's data before the recipes go to the players, so the module's screen and the
 * recipe viewer's page show the same one.
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID)
public final class TowerRecipes {

    private static final Map<RecipeManager, Map<GTRecipeType, List<GTRecipe>>> CACHE = new WeakHashMap<>();

    /** The recipe's number in its data. */
    public static final String NUMBER_TAG = "ashfall_recipe_number";

    private TowerRecipes() {}

    /** The recipes are about to be sent to a player (or to all of them after a reload). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeSync(OnDatapackSyncEvent event) {
        var module = GTRegistries.MACHINES.getValue(Identifier.fromNamespaceAndPath("gtceu", DistillationFacilityMachine.MODULE));
        if (module != null) all(module.getRecipeTypes());
    }

    /** The recipes of the type, by id (server side). */
    public static synchronized List<GTRecipe> of(GTRecipeType type) {
        RecipeManager manager = GTCEu.getMinecraftServer().getRecipeManager();
        return CACHE.computeIfAbsent(manager, m -> new HashMap<>()).computeIfAbsent(type, t -> {
            List<GTRecipe> list = new ArrayList<>();
            for (RecipeHolder<GTRecipe> holder : manager.recipeMap().byType(t)) {
                if (holder.value().id != null) list.add(holder.value());
            }
            list.sort(Comparator.comparing(recipe -> recipe.id.toString()));
            for (int n = 0; n < list.size(); n++) {
                GTRecipe recipe = list.get(n);
                // a tag of the recipe's own: recipes without data share one
                CompoundTag data = recipe.data == null ? new CompoundTag() : recipe.data.copy();
                data.putInt(NUMBER_TAG, n + 1);
                recipe.data = data;
            }
            return list;
        });
    }

    /** All the recipes of the tower's types, a type after the other. */
    public static List<GTRecipe> all(GTRecipeType[] types) {
        List<GTRecipe> all = new ArrayList<>();
        for (GTRecipeType type : types) all.addAll(of(type));
        return all;
    }

    /** The recipe's ID: what it mainly makes and its number in its type, "Naphtha 14". */
    public static Component idOf(GTRecipe recipe) {
        return nameOf(recipe).copy().append(" " + recipe.data.getIntOr(NUMBER_TAG, 0));
    }

    /** The first fluid the recipe makes, else its first item, else the last part of its id. */
    public static Component nameOf(GTRecipe recipe) {
        for (Content content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            FluidStack stack = fluidOf(content);
            if (!stack.isEmpty()) return stack.getHoverName();
        }
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            ItemStack stack = itemOf(content);
            if (!stack.isEmpty()) return stack.getHoverName();
        }
        String path = recipe.id == null ? "recipe" : recipe.id.getPath();
        return Component.literal(path.substring(path.lastIndexOf('/') + 1).replace('_', ' '));
    }

    /** The first fluid of an output, empty if it has none. */
    public static FluidStack fluidOf(Content content) {
        FluidStack[] stacks = Contents.fluids(content);
        return stacks.length == 0 ? FluidStack.EMPTY : stacks[0];
    }

    /** The first item of an output, empty if it has none. */
    public static ItemStack itemOf(Content content) {
        ItemStack[] stacks = Contents.items(content);
        return stacks.length == 0 ? ItemStack.EMPTY : stacks[0];
    }
}
