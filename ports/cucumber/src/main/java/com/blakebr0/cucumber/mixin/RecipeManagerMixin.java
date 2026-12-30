package com.blakebr0.cucumber.mixin;

import com.blakebr0.cucumber.helper.RecipeHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.List;

@Mixin(RecipeManager.class)
public class RecipeManagerMixin {
    @Redirect(
            method = "<init>(Lnet/minecraft/core/HolderLookup$Provider;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/RecipeMap;create(Lnet/minecraft/core/HolderLookup;)Lnet/minecraft/world/item/crafting/RecipeMap;")
    )
    private RecipeMap cucumber$createRecipeMap(HolderLookup<Recipe<?>> recipeRegistries, HolderLookup.Provider registries) {
        List<RecipeHolder<?>> recipeHolders = new ArrayList<>();
        recipeRegistries.listElements().forEach(holder ->
                recipeHolders.add(new RecipeHolder<>(holder.key(), holder.value())));
        RecipeHelper.fireRecipeManagerLoadingEvent((RecipeManager) (Object) this, registries, recipeHolders);
        return RecipeMap.createClient(recipeHolders);
    }
}
