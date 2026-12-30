package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.ashfall.upscale.pipeline.UpscalerManager;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Early Vulkan instance creation hook appending NVIDIA Streamline's queried {@code VkInstance}
 * extensions ONLY when supported by the system Vulkan loader.
 */
@Mixin(VulkanInstance.class)
public abstract class VulkanInstanceMixin {

    @Shadow
    @Final
    private Set<String> enabledExtensions;

    @Shadow
    private Set<String> getSupportedInstanceExtensions() {
        throw new AssertionError();
    }

    @Inject(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanDebug;create(ILjava/util/Set;Ljava/util/Set;)Lcom/mojang/renderpearl/backend/vulkan/VulkanDebug;"
            )
    )
    private void ashfallUpscale$appendStreamlineInstanceExtensions(
            String applicationName, int applicationVersion, int debugVerbosity, boolean validation, CallbackInfo ci
    ) {
        StreamlineVulkanBootstrap bootstrap = StreamlineVulkanBootstrap.get();
        if (!bootstrap.initializeEarly(UpscalerManager.defaultNativeSearchDirs())) {
            return;
        }
        try {
            Set<String> available = this.getSupportedInstanceExtensions();
            List<String> merged = bootstrap.mergeSupportedInstanceExtensions(
                    new ArrayList<>(this.enabledExtensions), available);
            this.enabledExtensions.addAll(merged);
        } catch (Throwable ignored) {
            // Never disrupt Blaze3D Vulkan instance startup
        }
    }
}
