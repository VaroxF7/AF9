package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.UpscalerManager;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** DLSS's device extensions and Vulkan 1.2 features as a Blaze3D {@link FeatureSet}. */
public final class StreamlineFeatureSet {

    private static final Logger LOGGER = LoggerFactory.getLogger("AshfallUpscale/DLSS");

    private static FeatureSet dlss;

    private StreamlineFeatureSet() {
    }

    public static Set<FeatureSet> addTo(Set<FeatureSet> optional) {
        StreamlineVulkanBootstrap bootstrap = StreamlineVulkanBootstrap.get();
        // Blaze3D collects the optional sets before it creates the Vulkan instance, so Streamline has to start here.
        if (!bootstrap.initializeEarly(UpscalerManager.defaultNativeSearchDirs())) {
            return optional;
        }
        try {
            if (dlss == null) {
                dlss = create(bootstrap.requiredDeviceExtensions(), bootstrap.requiredVulkan12Features());
            }
        } catch (RuntimeException e) { // a feature name this LWJGL does not know
            LOGGER.warn("DLSS asks for an unknown Vulkan feature", e);
            return optional;
        }
        Set<FeatureSet> all = new HashSet<>(optional);
        all.add(dlss);
        return all;
    }

    static FeatureSet create(List<String> extensions, List<String> vulkan12Features) {
        Set<VulkanFeature> features = new HashSet<>();
        for (String name : vulkan12Features) {
            features.add(new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, name));
        }
        return new FeatureSet("NVIDIA DLSS", Set.copyOf(extensions), features, StreamlineFeatureSet::isNvidia);
    }

    private static boolean isNvidia(VkPhysicalDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            VK10.vkGetPhysicalDeviceProperties(device, properties);
            return properties.vendorID() == VulkanDeviceHandles.VENDOR_NVIDIA;
        }
    }

    public static void onDeviceFeaturesChosen(FeatureSet enabled, int vendorId) {
        StreamlineVulkanBootstrap.get().onDeviceFeaturesChosen(vendorId,
                vendorId == VulkanDeviceHandles.VENDOR_NVIDIA && dlss != null && enabled.contains(dlss));
    }
}
