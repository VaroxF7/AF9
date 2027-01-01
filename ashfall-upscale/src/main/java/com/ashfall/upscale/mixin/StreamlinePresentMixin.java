package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Presents through Streamline while DLSS is available, so that it can release each frame's resources. */
@Mixin(VulkanGpuSurface.class)
public abstract class StreamlinePresentMixin {

    @WrapOperation(
            method = "present",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkQueuePresentKHR(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkPresentInfoKHR;)I"
            )
    )
    private int ashfallUpscale$presentThroughStreamline(VkQueue queue, VkPresentInfoKHR presentInfo, Operation<Integer> original) {
        StreamlineVulkanBootstrap bootstrap = StreamlineVulkanBootstrap.get();
        return bootstrap.ownsPresent()
                ? bootstrap.queuePresent(queue.address(), presentInfo.address())
                : original.call(queue, presentInfo);
    }
}
