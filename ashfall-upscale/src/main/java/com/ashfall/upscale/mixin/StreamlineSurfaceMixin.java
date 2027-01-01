package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** DLSS needs its per-frame call inside {@code vkQueuePresentKHR}, which the DXGI window surface never makes. */
@Mixin(VulkanDevice.class)
public abstract class StreamlineSurfaceMixin {

    @ModifyVariable(method = "createSurface", at = @At("HEAD"), argsOnly = true)
    private boolean ashfallUpscale$presentThroughVulkan(boolean dxgi) {
        return dxgi && !StreamlineVulkanBootstrap.get().ownsPresent();
    }
}
