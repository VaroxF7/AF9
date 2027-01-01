package com.gregtechceu.gtceu.core.mixins;

import com.gregtechceu.gtceu.data.dynamic.DynamicRecipeHandler;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.crafting.RecipeManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RecipeManager.class, priority = 500)
public abstract class RecipeManagerMixin {

    @Unique
    private HolderLookup.Provider gtceu$registries;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void gtceu$storeRegistries(HolderLookup.Provider registries, CallbackInfo ci) {
        this.gtceu$registries = registries;
    }

    @Inject(method = "finalizeRecipeLoading", at = @At("HEAD"))
    private void gtceu$addDynamicRecipes(FeatureFlagSet enabledFlags, CallbackInfo ci) {
        if (this.gtceu$registries != null) {
            DynamicRecipeHandler.handleRecipes((RecipeManager) (Object) this, this.gtceu$registries);
            this.gtceu$registries = null;
        }
    }
}
