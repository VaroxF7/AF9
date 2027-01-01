package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.ShaderPackCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Offers the upscaler's camera offset to shader packs. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
public abstract class IrisCommonUniformsMixin {

    @Inject(method = "generalCommonUniforms", at = @At("RETURN"))
    private static void ashfallUpscale$addJitter(@Coerce Object uniforms, @Coerce Object updateNotifier,
                                                 @Coerce Object directives, CallbackInfo ci) {
        ShaderPackCompat.registerUniform(uniforms);
    }
}
