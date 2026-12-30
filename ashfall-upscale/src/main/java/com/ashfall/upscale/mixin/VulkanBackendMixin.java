package com.ashfall.upscale.mixin;

import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Early Blaze3D {@code VulkanBackend} device-creation hook appending NVIDIA Streamline's queried
 * {@code VkDevice} extensions ({@code VK_NVX_binary_import}, {@code VK_NVX_image_view_handle},
 * {@code VK_KHR_push_descriptor}, etc.) ONLY when supported by the target NVIDIA {@code VkPhysicalDevice}.
 *
 * <p>On AMD (e.g. RX 9070 XT), Intel, and MoltenVK GPUs, {@code featureSet} is returned unmodified
 * and DLSS is cleanly hidden.
 */
@Mixin(VulkanBackend.class)
public abstract class VulkanBackendMixin {

    @ModifyVariable(
            method = "createDevice(Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;)Lorg/lwjgl/vulkan/VkDevice;",
            at = @At("HEAD"),
            argsOnly = true,
            index = 0
    )
    private static FeatureSet ashfallUpscale$appendStreamlineDeviceExtensions(
            FeatureSet featureSet,
            FeatureSet originalFeatureSet,
            VulkanPhysicalDevice physicalDevice
    ) {
        StreamlineVulkanBootstrap bootstrap = StreamlineVulkanBootstrap.get();
        if (!bootstrap.isDlssRequirementsReady() || physicalDevice == null) {
            return featureSet;
        }
        try {
            int vendorId = physicalDevice.vkPhysicalDeviceProperties().vendorID();
            Set<String> available = VulkanUtils.enumerateExtensions(physicalDevice.vkPhysicalDevice());
            List<String> merged = bootstrap.mergeSupportedDeviceExtensions(
                    vendorId, new ArrayList<>(featureSet.extensions()), available);
            if (merged.size() == featureSet.extensions().size()) {
                return featureSet;
            }
            return new FeatureSet(
                    featureSet.name(),
                    new LinkedHashSet<>(merged),
                    featureSet.features(),
                    featureSet.condition()
            );
        } catch (Throwable ignored) {
            return featureSet;
        }
    }
}
