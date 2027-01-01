package com.ashfall.core.mixin.client;

import com.ashfall.core.client.blur.MenuBlur;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The blur behind open screens is drawn when the world is finished and the GUI has not begun ({@link MenuBlur}). */
@Mixin(GameRenderer.class)
public abstract class MenuBlurMixin {

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
    private void ashfall$blurBehindScreens(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        MenuBlur.afterWorld(partialTick);
    }
}
