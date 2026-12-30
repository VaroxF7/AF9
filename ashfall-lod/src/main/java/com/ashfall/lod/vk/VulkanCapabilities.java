package com.ashfall.lod.vk;

import java.util.List;
import java.util.Set;

/**
 * Hardware capability &amp; vendor descriptor probed from Blaze3D's {@code VkPhysicalDevice}.
 */
public record VulkanCapabilities(
        int vendorId,
        String deviceName,
        int apiVersion,
        boolean meshShaderExt,
        boolean subgroupSizeControlExt,
        int minSubgroupSize,
        int maxSubgroupSize,
        boolean dynamicRenderingExt,
        boolean descriptorIndexingExt,
        boolean bufferDeviceAddressExt,
        boolean samplerFilterMinmaxExt,
        boolean timelineSemaphoreExt,
        boolean drawIndirectCountExt,
        boolean isMoltenVk
) {
    public static final int VENDOR_AMD = 0x1002;
    public static final int VENDOR_NVIDIA = 0x10DE;
    public static final int VENDOR_INTEL = 0x8086;
    public static final int VENDOR_APPLE = 0x106B;

    /** Device extensions requested via {@link Blaze3DVulkanBridge} at Blaze3D startup. */
    public static final List<String> REQUESTED_DEVICE_EXTENSIONS = List.of(
            "VK_EXT_mesh_shader",
            "VK_EXT_subgroup_size_control",
            "VK_KHR_dynamic_rendering",
            "VK_EXT_descriptor_indexing",
            "VK_KHR_buffer_device_address",
            "VK_EXT_sampler_filter_minmax",
            "VK_KHR_timeline_semaphore",
            "VK_KHR_draw_indirect_count"
    );

    public boolean isAmd() {
        return vendorId == VENDOR_AMD;
    }

    public boolean isNvidia() {
        return vendorId == VENDOR_NVIDIA;
    }

    public boolean supportsForcedWave32() {
        return subgroupSizeControlExt && minSubgroupSize <= 32 && maxSubgroupSize >= 32;
    }

    /**
     * Mandatory Wave32 enforcement on AMD RDNA 3/4 (e.g. RX 9070 XT) and NVIDIA RTX
     * when running {@code VK_EXT_mesh_shader} task/mesh stages.
     */
    public boolean requiresForcedWave32() {
        return (isAmd() || isNvidia()) && supportsForcedWave32();
    }

    public boolean supportsMeshShaderTier() {
        return meshShaderExt && dynamicRenderingExt && timelineSemaphoreExt && !isMoltenVk;
    }

    public boolean supportsVisibilityBufferTier() {
        return dynamicRenderingExt && bufferDeviceAddressExt && timelineSemaphoreExt;
    }

    public static List<String> filterSupportedExtensions(Set<String> deviceAvailableExtensions) {
        return REQUESTED_DEVICE_EXTENSIONS.stream()
                .filter(deviceAvailableExtensions::contains)
                .toList();
    }

    public static VulkanCapabilities rx9070XtProfile() {
        return new VulkanCapabilities(
                VENDOR_AMD, "AMD Radeon RX 9070 XT", (1 << 22) | (3 << 12),
                true, true, 32, 64,
                true, true, true, true, true, true, false
        );
    }

    public static VulkanCapabilities nvidiaRtxProfile() {
        return new VulkanCapabilities(
                VENDOR_NVIDIA, "NVIDIA GeForce RTX", (1 << 22) | (3 << 12),
                true, true, 32, 32,
                true, true, true, true, true, true, false
        );
    }

    public static VulkanCapabilities moltenVkProfile() {
        return new VulkanCapabilities(
                VENDOR_APPLE, "Apple Silicon (MoltenVK)", (1 << 22) | (2 << 12),
                false, false, 32, 32,
                true, true, false, false, true, true, true
        );
    }
}
