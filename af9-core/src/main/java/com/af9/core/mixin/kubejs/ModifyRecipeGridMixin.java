package com.af9.core.mixin.kubejs;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * KubeJS recipes that change their result for the player who crafts them (modifyResult) got no player from grids KubeJS does not know, such as Tinkers'
 * Crafting Station: Forge knows who is crafting. From Crafting Station Fix by Saereth (MIT, licenses/CraftingStationFix-MIT.txt).
 */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.recipe.ModifyRecipeCraftingGrid", remap = false)
public abstract class ModifyRecipeGridMixin {

    @Inject(method = "getPlayer", at = @At("RETURN"), cancellable = true, remap = false)
    private void af9$playerFromForge(CallbackInfoReturnable<Player> cir) {
        if (cir.getReturnValue() != null) return;
        Player player = ForgeHooks.getCraftingPlayer();
        if (player != null) cir.setReturnValue(player);
    }
}
