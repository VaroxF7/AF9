package com.ashfall.lod.mixin;

import com.ashfall.lod.vk.Blaze3DVulkanBridge;
import com.ashfall.lod.vk.VulkanCapabilities;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * Narrow client-only Mixin borrowing native Vulkan 1.2+ handles ({@code VkInstance},
 * {@code VkPhysicalDevice}, {@code VkDevice}, graphics &amp; transfer {@code VkQueue}s,
 * and enabled extension capabilities) from Minecraft 26.4.1 RenderPearl's {@link VulkanDevice}
 * into {@link Blaze3DVulkanBridge}.
 */
@Mixin(VulkanDevice.class)
public abstract class Blaze3DVulkanBackendMixin {

    @Shadow @Final private VulkanQueue graphicsQueue;
    @Shadow @Final private VulkanQueue transferQueue;

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void ashfallLod$captureVulkanHandles(
            VulkanInstance instance,
            VulkanPhysicalDevice physicalDevice,
            FeatureSet enabledFeatureSet,
            VkDevice vkDevice,
            long vma,
            CheckpointExtension checkpointExtension,
            CallbackInfo ci
    ) {
        VkPhysicalDeviceProperties props = physicalDevice.vkPhysicalDeviceProperties();
        Set<String> enabledExts = enabledFeatureSet.extensions();
        String devName = physicalDevice.deviceName();
        boolean isMolten = enabledExts.contains("VK_KHR_portability_subset")
                || (devName != null && devName.toLowerCase().contains("apple"));

        VulkanCapabilities caps = new VulkanCapabilities(
                props.vendorID(),
                devName == null ? "Unknown Vulkan GPU" : devName,
                props.apiVersion(),
                enabledExts.contains("VK_EXT_mesh_shader"),
                enabledExts.contains("VK_EXT_subgroup_size_control"),
                32,
                props.vendorID() == VulkanCapabilities.VENDOR_AMD ? 64 : 32,
                enabledExts.contains("VK_KHR_dynamic_rendering"),
                enabledExts.contains("VK_EXT_descriptor_indexing"),
                enabledExts.contains("VK_KHR_buffer_device_address"),
                enabledExts.contains("VK_EXT_sampler_filter_minmax"),
                true, // timelineSemaphore is in RenderPearl REQUIRED_FEATURESET
                enabledExts.contains("VK_KHR_draw_indirect_count"),
                isMolten
        );

        Blaze3DVulkanBridge bridge = new Blaze3DVulkanBridge(
                instance.vkInstance().address(),
                physicalDevice.vkPhysicalDevice().address(),
                vkDevice.address(),
                this.graphicsQueue.vkQueue().address(),
                this.graphicsQueue.queueFamilyIndex(),
                this.transferQueue != null ? this.transferQueue.vkQueue().address() : this.graphicsQueue.vkQueue().address(),
                this.transferQueue != null ? this.transferQueue.queueFamilyIndex() : this.graphicsQueue.queueFamilyIndex(),
                caps
        );
        Blaze3DVulkanBridge.install(bridge);
    }
}
