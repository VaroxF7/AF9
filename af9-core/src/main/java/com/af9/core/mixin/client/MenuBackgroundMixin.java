package com.af9.core.mixin.client;

import com.af9.core.client.blur.MenuBlur;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Screens shade the world with the colours of the blur's settings, fading in with it, in place of vanilla's fixed dark grey ({@link MenuBlur}). */
@Mixin(Screen.class)
public abstract class MenuBackgroundMixin {

    @ModifyConstant(method = "renderBackground", constant = @Constant(intValue = 0xC0101010), require = 0)
    private int af9$topShade(int vanilla) {
        return MenuBlur.shade(false, vanilla);
    }

    @ModifyConstant(method = "renderBackground", constant = @Constant(intValue = 0xD0101010), require = 0)
    private int af9$bottomShade(int vanilla) {
        return MenuBlur.shade(true, vanilla);
    }
}
