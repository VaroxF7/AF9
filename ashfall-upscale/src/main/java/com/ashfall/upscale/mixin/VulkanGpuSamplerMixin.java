package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.WorldUpscaler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Gives samplers that are created during the upscaled world pass the mip bias upscaling needs. */
@Mixin(VulkanGpuSampler.class)
public abstract class VulkanGpuSamplerMixin {

    @ModifyArg(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkSamplerCreateInfo;mipLodBias(F)Lorg/lwjgl/vulkan/VkSamplerCreateInfo;"),
            require = 1
    )
    private float ashfallUpscale$biasMipLevel(float bias) {
        return bias + WorldUpscaler.get().activeTextureLodBias();
    }
}
