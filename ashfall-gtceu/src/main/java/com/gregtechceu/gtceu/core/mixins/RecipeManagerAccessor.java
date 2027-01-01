package com.gregtechceu.gtceu.core.mixins;

import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Collection;

@Mixin(RecipeManager.class)
public interface RecipeManagerAccessor {

    @Mutable
    @Accessor("recipes")
    void gtceu$setRecipes(RecipeMap recipes);

    @Mutable
    @Accessor("learnableRecipes")
    void gtceu$setLearnableRecipes(Collection<RecipeHolder<?>> recipes);
}
