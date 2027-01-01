package com.ashfall.core.startup;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifierList;
import com.gregtechceu.gtceu.api.registry.registrate.entry.MachineEntry;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Recipe types and recipe modifiers added to GregTech's own machines. Common setup, before any machine is created. */
public final class MachineModes {

    private MachineModes() {}

    /** More modes for a machine: {@code gtceu:<path>} recipe types. Its mode tab switches between them. */
    public static void add(MachineDefinition machine, String... paths) {
        for (String path : paths) {
            Identifier id = Identifier.fromNamespaceAndPath("gtceu", path);
            if (AshfallMachines.recipeType(id) == null) {
                AshfallCore.LOGGER.warn("Recipe type {} not found", id);
                continue;
            }
            ResourceKey<RecipeType<?>> key = ResourceKey.create(Registries.RECIPE_TYPE, id);
            DeferredHolder<RecipeType<?>, GTRecipeType> holder = DeferredHolder.create(Registries.RECIPE_TYPE, key);
            machine.addRecipeTypes(holder);
        }
    }

    /** As above for every tier of a machine; the array has a hole for every tier without one. */
    public static void add(MachineEntry<MachineDefinition>[] tiers, String... paths) {
        for (MachineEntry<MachineDefinition> tier : tiers) {
            if (tier != null) add(tier.get(), paths);
        }
    }

    /** A modifier that runs before the machine's own. */
    public static void modifyFirst(MachineDefinition machine, RecipeModifier modifier) {
        RecipeModifier original = machine.getRecipeModifier();
        machine.setRecipeModifier(original == null ? modifier : new RecipeModifierList(modifier, original));
    }
}
