package com.gregtechceu.gtceu.common.data;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.recipe.*;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class GTRecipeSerializers {

    private static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS = DeferredRegister
            .create(Registries.RECIPE_SERIALIZER, GTCEu.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<StrictShapedRecipe>> CRAFTING_SHAPED_STRICT = RECIPE_SERIALIZERS
            .register("crafting_shaped_strict", () -> StrictShapedRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ShapedEnergyTransferRecipe>> CRAFTING_SHAPED_ENERGY_TRANSFER = RECIPE_SERIALIZERS
            .register("crafting_shaped_energy_transfer", () -> ShapedEnergyTransferRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ShapedFluidContainerRecipe>> CRAFTING_SHAPED_FLUID_CONTAINER = RECIPE_SERIALIZERS
            .register("crafting_shaped_fluid_container", () -> ShapedFluidContainerRecipe.SERIALIZER);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ToolHeadReplaceRecipe>> CRAFTING_TOOL_HEAD_REPLACE = RECIPE_SERIALIZERS
            .register("crafting_tool_head_replace", () -> ToolHeadReplaceRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<FacadeCoverRecipe>> CRAFTING_FACADE_COVER = RECIPE_SERIALIZERS
            .register("crafting_facade_cover", () -> FacadeCoverRecipe.SERIALIZER);

    public static void init(IEventBus modBus) {
        RECIPE_SERIALIZERS.register(modBus);
    }
}
