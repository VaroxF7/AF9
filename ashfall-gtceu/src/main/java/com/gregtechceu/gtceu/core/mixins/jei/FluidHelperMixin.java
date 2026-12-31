package com.gregtechceu.gtceu.core.mixins.jei;

import net.minecraft.world.entity.player.Player;
import java.util.ArrayList;
import com.gregtechceu.gtceu.client.TooltipsHandler;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.fluids.FluidStack;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import mezz.jei.neoforge.platform.FluidHelper;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

@Mixin(value = FluidHelper.class, remap = false)
public class FluidHelperMixin {

    @WrapMethod(method = "getTooltip(Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;",
                remap = false,
                require = 0)
    private List<Component> gtceu$addFluidTooltips(FluidStack ingredient, Player player, Item.TooltipContext context,
                                                   TooltipFlag flag, Operation<List<Component>> original) {
        List<Component> tooltip = new ArrayList<>(original.call(ingredient, player, context, flag));
        TooltipsHandler.appendFluidTooltips(ingredient, tooltip::add, flag, context);
        return tooltip;
    }
}
