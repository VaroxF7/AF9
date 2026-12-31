package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.WorldUpscaler;
import com.mojang.blaze3d.systems.SamplerCache;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hands out mip-biased samplers during the upscaled world pass, for example to Ashfall LOD. */
@Mixin(SamplerCache.class)
public abstract class SamplerCacheMixin {

    @Inject(method = "getSampler", at = @At("HEAD"), cancellable = true, require = 1)
    private void ashfallUpscale$biasedSampler(AddressMode u, AddressMode v, FilterMode min, FilterMode mag,
                                              boolean useMipmaps, CallbackInfoReturnable<GpuSampler> cir) {
        GpuSampler sampler = useMipmaps ? WorldUpscaler.get().mipmapSampler(u, v, min, mag) : null;
        if (sampler != null) {
            cir.setReturnValue(sampler);
        }
    }
}
