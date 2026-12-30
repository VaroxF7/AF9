package com.ashfall.upscale.mixin;

import com.ashfall.upscale.pipeline.UpscalerManager;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures Blaze3D's live Vulkan device handles right before {@code physicalDevice.close()}
 * inside {@link VulkanDevice}'s constructor and initializes {@link UpscalerManager}.
 */
@Mixin(VulkanDevice.class)
public abstract class VulkanDeviceMixin {

    @Shadow
    @Final
    private VulkanInstance instance;

    @Shadow
    @Final
    private VkDevice vkDevice;

    @Shadow
    @Final
    private VulkanQueue graphicsQueue;

    @Shadow
    @Final
    private VulkanQueue computeQueue;

    @Inject(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;close()V"
            )
    )
    private void ashfallUpscale$captureVulkanHandles(
            VulkanInstance instanceArg,
            VulkanPhysicalDevice physicalDevice,
            FeatureSet enabledFeatureSet,
            VkDevice vkDeviceArg,
            long vma,
            CheckpointExtension checkpointExtension,
            CallbackInfo ci
    ) {
        try {
            long getDevProcAddr = VK.getFunctionProvider().getFunctionAddress("vkGetDeviceProcAddr");
            int vendorId = physicalDevice.vkPhysicalDeviceProperties().vendorID();
            int deviceId = physicalDevice.vkPhysicalDeviceProperties().deviceID();
            String deviceName = physicalDevice.deviceName();
            int driverId = physicalDevice.vkPhysicalDeviceDriverProperties().driverID();
            boolean moltenVk = driverId == 14 /* VK_DRIVER_ID_MOLTENVK */ || vendorId == VulkanDeviceHandles.VENDOR_APPLE;

            int gfxFamily = graphicsQueue.queueFamilyIndex();
            int gfxIdx = physicalDevice.graphicsQueueFamilyAndIndex() != null
                    ? physicalDevice.graphicsQueueFamilyAndIndex().rightInt() : 0;
            int cmpFamily = computeQueue.queueFamilyIndex();
            int cmpIdx = physicalDevice.computeQueueFamilyAndIndex() != null
                    ? physicalDevice.computeQueueFamilyAndIndex().rightInt() : gfxIdx;

            VulkanDeviceHandles handles = new VulkanDeviceHandles(
                    instance.vkInstance().address(),
                    physicalDevice.vkPhysicalDevice().address(),
                    vkDevice.address(),
                    graphicsQueue.vkQueue().address(),
                    gfxFamily,
                    gfxIdx,
                    computeQueue.vkQueue().address(),
                    cmpFamily,
                    cmpIdx,
                    getDevProcAddr,
                    vendorId,
                    deviceId,
                    deviceName,
                    moltenVk
            );
            UpscalerManager.get().onVulkanDeviceCreated(handles, vkDevice);
        } catch (Throwable ignored) {
            // Keep Blaze3D initialization resilient
        }
    }
}
