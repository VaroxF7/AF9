package com.af9.core.mixin.tconstruct;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import slimeknights.tconstruct.tables.block.entity.table.CraftingStationBlockEntity;

/**
 * Shift-clicking the result of Tinkers' Crafting Station: Tinkers hands over the stack it has already emptied by moving it into the inventory, so everything
 * that listens for a crafted item (quests, statistics, KubeJS) was told about nothing (Tinkers' issue 5599). The result is worked out again for the player.
 * From Crafting Station Fix by Saereth (MIT, licenses/CraftingStationFix-MIT.txt).
 */
@Pseudo
@Mixin(targets = "slimeknights.tconstruct.tables.menu.CraftingStationContainerMenu", remap = false)
public abstract class CraftingStationMenuMixin {

    // quickMoveStack, by both of its names: the refmap knows nothing about a class that is not on the compile path
    @Redirect(method = {"quickMoveStack", "m_7648_"}, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lslimeknights/tconstruct/tables/block/entity/table/CraftingStationBlockEntity;takeResult(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V"))
    private void af9$takeTheRealResult(CraftingStationBlockEntity station, Player player, ItemStack result, int amount) {
        ItemStack real = station.getResultForPlayer(player);
        if (real.isEmpty()) {
            station.takeResult(player, result, amount);
        } else {
            station.takeResult(player, real, real.getCount());
        }
    }
}
