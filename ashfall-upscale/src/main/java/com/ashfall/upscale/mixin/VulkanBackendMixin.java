package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineFeatureSet;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells the DLSS setup whether Blaze3D accepted its feature set for the chosen graphics card. */
@Mixin(VulkanBackend.class)
public abstract class VulkanBackendMixin {

    @Inject(
            method = "createDevice(Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;)Lorg/lwjgl/vulkan/VkDevice;",
            at = @At("HEAD")
    )
    private static void ashfallUpscale$recordDlssFeatures(
            FeatureSet featureSet, VulkanPhysicalDevice physicalDevice, CallbackInfoReturnable<VkDevice> cir
    ) {
        StreamlineFeatureSet.onDeviceFeaturesChosen(featureSet, physicalDevice.vkPhysicalDeviceProperties().vendorID());
    }
}
