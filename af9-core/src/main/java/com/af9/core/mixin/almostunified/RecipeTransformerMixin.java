package com.af9.core.mixin.almostunified;

import com.af9.core.recipes.UnifiedDuplicateIndex;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AlmostUnified's duplicate check compared every unified recipe with every recipe of its type (about 50 million JSON
 * comparisons, 20 to 34 s of the world creation screen). It now only compares a recipe with the candidates that agree
 * with it on every field the type does not ignore, which is all a duplicate can be ({@link UnifiedDuplicateIndex}).
 * Which recipes are duplicates, which one is kept and the order they are handled in do not change. If AlmostUnified's
 * classes ever look different, nothing is narrowed and the original loop runs.
 */
@Pseudo
@Mixin(targets = "com.almostreliable.unified.recipe.RecipeTransformer", remap = false)
public abstract class RecipeTransformerMixin {

    @Inject(method = "handleDuplicates(Ljava/util/Collection;Ljava/util/List;)Ljava/util/Set;", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void af9$handleDuplicates(Collection<Object> unified, List<Object> all, CallbackInfoReturnable<Set<Object>> cir) {
        @SuppressWarnings("unchecked")
        Set<Object> result = (Set<Object>) UnifiedDuplicateIndex.handleDuplicates(this, unified, all);
        if (result != null) cir.setReturnValue(result);
    }

    @Inject(method = "transformRecipes(Ljava/util/Map;Z)Lcom/almostreliable/unified/recipe/RecipeTransformer$Result;",
            at = @At("RETURN"), remap = false, require = 0)
    private void af9$clearIndex(Map<?, ?> recipes, boolean client, CallbackInfoReturnable<Object> cir) {
        UnifiedDuplicateIndex.clear();
    }
}
