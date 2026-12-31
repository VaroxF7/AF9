package com.gregtechceu.gtceu.data.dynamic;

import com.gregtechceu.gtceu.data.recipe.misc.PotionRecipes;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.material.ItemMaterialData;
import com.gregtechceu.gtceu.api.machine.trait.customlogic.SteamBoilerLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.lookup.MapIngredientPool;
import com.gregtechceu.gtceu.api.recipe.lookup.RecipeManagerHandler;
import com.gregtechceu.gtceu.common.data.GTRecipes;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.core.mixins.RecipeManagerAccessor;
import com.gregtechceu.gtceu.core.mixins.ServerAdvancementManagerAccessor;
import com.gregtechceu.gtceu.data.pack.GTDynamicDataPack;
import com.gregtechceu.gtceu.data.recipe.GTCraftingComponents;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.recipe.misc.RecyclingRecipes;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.*;
import net.neoforged.neoforge.common.conditions.ICondition;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Adds the recipes GregTech makes in code. This happens when all data is loaded, tags are bound and items have their
 * components, so recipes are handed to the game as they are and don't have to be written to JSON first.
 */
@ApiStatus.Internal
public final class DynamicRecipeHandler {

    private DynamicRecipeHandler() {}

    private static final ICondition.IContext CONDITIONS = new ICondition.IContext() {

        @Override
        @SuppressWarnings("unchecked")
        public <T> boolean isTagLoaded(TagKey<T> key) {
            Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(key.registry().identifier());
            return registry != null && registry.get(key).isPresent();
        }
    };

    /** Unlock advancements of our recipes, until the server they belong to can take them. */
    private static final Map<Identifier, AdvancementHolder> ADVANCEMENTS = new LinkedHashMap<>();

    public static void handleRecipes(RecipeManager recipeManager, HolderLookup.Provider registries) {
        long startTime = System.currentTimeMillis();
        ADVANCEMENTS.clear();

        // keeps the order of the original recipes, and lets ours replace those of the same id
        Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipes = new LinkedHashMap<>();
        recipeManager.getRecipes().forEach(holder -> recipes.put(holder.id(), holder));

        // first, remove old recipes & clear caches
        GTRecipes.recipeRemoval(id -> recipes.remove(ResourceKey.create(Registries.RECIPE, id)));
        SteamBoilerLogic.clearBoilerRecipeCaches();
        GTCraftingComponents.init();

        DynamicRecipeOutput output = new DynamicRecipeOutput(registries) {

            @Override
            public void accept(ResourceKey<Recipe<?>> id, Recipe<?> recipe, @Nullable AdvancementHolder advancement,
                               ICondition @NotNull... conditions) {
                for (ICondition condition : conditions) {
                    if (!condition.test(CONDITIONS)) return;
                }
                recipes.put(id, new RecipeHolder<>(id, recipe));
                if (ConfigHolder.INSTANCE.dev.dumpRecipes) dump(id, recipe, registries);
                if (advancement != null) ADVANCEMENTS.put(advancement.id(), advancement);
            }
        };

        generateChildRecipes(new ArrayList<>(recipes.values()), output);
        GTRecipes.recipeAddition(output);
        PotionRecipes.init(List.copyOf(recipes.values()), output);
        RecyclingRecipes.init(output);
        ItemMaterialData.resolveItemMaterialInfos(output);

        RecipeManagerAccessor accessor = (RecipeManagerAccessor) recipeManager;
        accessor.gtceu$setRecipes(RecipeMap.createClient(List.copyOf(recipes.values())));
        accessor.gtceu$setLearnableRecipes(recipes.values().stream().filter(r -> !r.value().isSpecial()).toList());

        addRecipesToLookup(recipeManager);
        MinecraftServer server = GTCEu.getMinecraftServer();
        // this is a reload if there is a server already, otherwise it takes them when it starts
        if (server != null) addAdvancements(server.getAdvancements());

        GTCEu.LOGGER.info("GregTech dynamic recipe generation took {}ms", System.currentTimeMillis() - startTime);
    }

    /** Recipes from data packs get the same derived recipes as those made in code. */
    private static void generateChildRecipes(List<RecipeHolder<?>> originalRecipes, DynamicRecipeOutput output) {
        for (RecipeHolder<?> holder : originalRecipes) {
            if (holder.value() instanceof GTRecipe gtRecipe) {
                new GTRecipeBuilder(gtRecipe, gtRecipe.recipeType)
                        .id(holder.id().identifier().withPath(path -> path.substring(path.indexOf('/') + 1)))
                        .onSave(gtRecipe.recipeType.getRecipeBuilder().onSave)
                        .save(output);
            }
        }
    }

    public static void addAdvancements(ServerAdvancementManager manager) {
        if (ADVANCEMENTS.isEmpty()) return;
        Map<Identifier, AdvancementHolder> all = new LinkedHashMap<>();
        manager.getAllAdvancements().forEach(advancement -> all.put(advancement.id(), advancement));
        all.putAll(ADVANCEMENTS);
        ADVANCEMENTS.clear();

        AdvancementTree tree = new AdvancementTree();
        tree.addAll(all.values());
        tree.repositionNodes();
        ServerAdvancementManagerAccessor accessor = (ServerAdvancementManagerAccessor) manager;
        accessor.gtceu$setAdvancements(Collections.unmodifiableMap(all));
        accessor.gtceu$setTree(tree);
    }

    private static void dump(ResourceKey<Recipe<?>> id, Recipe<?> recipe, HolderLookup.Provider registries) {
        JsonElement json = Recipe.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, registries), recipe)
                .getOrThrow();
        GTDynamicDataPack.addResource(GTDynamicDataPack.RECIPE_ID_CONVERTER.idToFile(id.identifier()), json);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void addRecipesToLookup(RecipeManager recipeManager) {
        RecipeMap recipes = recipeManager.recipeMap();
        for (RecipeType<?> t : BuiltInRegistries.RECIPE_TYPE) {
            if (!(t instanceof GTRecipeType recipeType)) {
                continue;
            }
            recipeType.beginStagingRecipes();

            for (var entry : recipeType.getProxyRecipes().entrySet()) {
                Collection<RecipeHolder<?>> proxied = (Collection) recipes.byType((RecipeType) entry.getKey());
                if (proxied.isEmpty()) {
                    continue;
                }
                RecipeManagerHandler.addProxyRecipesToLookup(proxied, recipeType, entry.getKey(), entry.getValue());
            }

            RecipeManagerHandler.addRecipesToLookup(recipes.byType(recipeType), recipeType);
            recipeType.completeStagingRecipes();
        }
        MapIngredientPool.clear();
    }
}
