package com.af9.core.mixin.client;

import mezz.jei.api.gui.builder.ITooltipBuilder;

import com.lowdragmc.lowdraglib.gui.ingredient.IRecipeIngredientSlot;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * GregTech's recipe pages in JEI show no item or fluid names or tooltips on JEI 15.54 and newer.
 * <p>
 * LDLib 1.0.40.b (bundled in GTCEu) draws the slots of its recipe pages with its own JEI ingredient renderer, the
 * anonymous class in {@code ModularUIRecipeCategory.addJEISlot}. That renderer overrides the two old tooltip methods
 * only: {@code getTooltip(ingredient, flag)} returns an empty list and {@code getTooltip(builder, ingredient, flag)}
 * adds the slot's real lines. JEI 15.54 added {@code getTooltip(builder, ingredient, player, flag)} and now calls that
 * one; its default fills the builder from the list method, which is empty, so only JEI's own "Recipe By" line is left.
 * <p>
 * This adds the new method to that renderer, with the same body as LDLib's old rich one. On a JEI without the
 * new method it is never called. The newest LDLib (1.0.52.a) still lacks it; when LDLib has it, drop this mixin
 * (the added method would then clash with LDLib's own).
 */
@Pseudo
@Mixin(targets = "com.lowdragmc.lowdraglib.jei.ModularUIRecipeCategory$2", remap = false)
public abstract class LdlibJeiSlotTooltipMixin {

    /** The slot the renderer was made for (the anonymous class's captured variable). */
    @Shadow(remap = false)
    @Final
    private IRecipeIngredientSlot val$slot;

    /** JEI 15.54+'s rich tooltip method of IIngredientRenderer, which LDLib does not override. */
    public void getTooltip(ITooltipBuilder tooltip, Object ingredient, @Nullable Player player, TooltipFlag flag) {
        tooltip.addAll(this.val$slot.getFullTooltipTexts());
    }
}
