package com.gregtechceu.gtceu.core.mixins;

import com.gregtechceu.gtceu.api.item.tool.GTToolItem;

import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {

    /** Tools are repaired by several forms of their material and by other tools of it, which a component can't tell. */
    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void gtceu$isValidRepairItem(ItemStack repairItem, CallbackInfoReturnable<Boolean> cir) {
        ItemStack self = (ItemStack) (Object) this;
        if (self.getItem() instanceof GTToolItem tool) {
            cir.setReturnValue(tool.isValidRepairItem(self, repairItem));
        }
    }
}
