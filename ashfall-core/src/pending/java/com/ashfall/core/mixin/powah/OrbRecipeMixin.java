package com.ashfall.core.mixin.powah;

import java.util.List;

import com.ashfall.core.compat.powah.OrbCounts;
import com.ashfall.core.compat.powah.OrbRecipes;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import owmii.powah.lib.logistics.inventory.RecipeWrapper;

/**
 * Powah's Energizing Orb recipe with counted ingredients: it carries the counts ({@link OrbCounts}) and matches the orb's
 * slots against them. Powah's method keeps its own name (it specialises the recipe's container type), so it is
 * {@code matches} in the game; the target is Powah's class by name, without Powah on the compile path (stubs only).
 */
@Pseudo
@Mixin(targets = "owmii.powah.block.energizing.EnergizingRecipe", remap = false)
public abstract class OrbRecipeMixin implements OrbCounts {

    @Unique
    private int[] ashfall$counts = new int[0];

    @Unique
    private boolean[] ashfall$nc = new boolean[0];

    @Override
    public int[] ashfallCounts() {
        return ashfall$counts;
    }

    @Override
    public void ashfallSetCounts(int[] counts) {
        ashfall$counts = counts;
    }

    @Override
    public boolean[] ashfallNc() {
        return ashfall$nc;
    }

    @Override
    public void ashfallSetNc(boolean[] nc) {
        ashfall$nc = nc;
    }

    @Override
    public boolean ashfallCounted() {
        for (int count : ashfall$counts) {
            if (count > 1) return true;
        }
        for (boolean keep : ashfall$nc) {
            if (keep) return true;
        }
        return false;
    }

    @Inject(method = "matches(Lowmii/powah/lib/logistics/inventory/RecipeWrapper;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void ashfall$matches(RecipeWrapper inv, Level level, CallbackInfoReturnable<Boolean> cir) {
        List<Ingredient> ingredients = ((Recipe<?>) (Object) this).getIngredients();
        ItemStack result = ((Recipe<?>) (Object) this).getResultItem(RegistryAccess.EMPTY);
        cir.setReturnValue(OrbRecipes.matches(ingredients, ashfall$counts, inv, result));
    }
}
