package com.blakebr0.mysticalagriculture.compat.gtceu;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import net.minecraft.data.recipes.RecipeOutput;

@GTAddon(MysticalAgriculture.MOD_ID)
public final class MysticalGregTechAddon implements IGTAddon {
    @Override
    public GTRegistrate getRegistrate() {
        return GregTechCompat.REGISTRATE;
    }

    @Override
    public void addRecipes(RecipeOutput output) {
        GregTechRecipes.init(output);
    }
}
