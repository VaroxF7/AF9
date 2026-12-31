package com.ashfall.lod.mixin;

import com.ashfall.lod.render.LodClient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Same as in the vanilla renderer: with a LOD behind them, new chunks appear at once instead of fading in from the fog. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager", remap = false)
public abstract class SodiumChunkFadeMixin {

    @ModifyExpressionValue(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"),
            require = 0)
    private Object ashfall_lod$noFade(Object original) {
        return original instanceof Double && LodClient.isShowing() ? (Object) 0.0 : original;
    }
}
