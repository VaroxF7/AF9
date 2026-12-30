package com.ashfall.upscale.pipeline;

/**
 * Borrowed Vulkan device handles obtained from Minecraft 26.4 Blaze3D {@code VulkanBackend}.
 * All handles are raw 64-bit Vulkan object handles / function pointers (0L when unavailable).
 */
public record VulkanDeviceHandles(
        long vkInstance,
        long vkPhysicalDevice,
        long vkDevice,
        long graphicsQueue,
        int graphicsQueueFamily,
        int graphicsQueueIndex,
        long computeQueue,
        int computeQueueFamily,
        int computeQueueIndex,
        long vkGetDeviceProcAddr,
        int vendorId,
        int deviceId,
        String deviceName,
        boolean moltenVk
) {
    public static final int VENDOR_AMD = 0x1002;
    public static final int VENDOR_NVIDIA = 0x10DE;
    public static final int VENDOR_INTEL = 0x8086;
    public static final int VENDOR_APPLE = 0x106B;

    public boolean isValid() {
        return vkInstance != 0L && vkPhysicalDevice != 0L && vkDevice != 0L;
    }

    public boolean isNvidia() {
        return vendorId == VENDOR_NVIDIA;
    }

    public boolean isAmd() {
        return vendorId == VENDOR_AMD;
    }

    /** Effective compute queue family (falls back to graphics queue family when unified). */
    public int effectiveComputeQueueFamily() {
        return computeQueue != 0L ? computeQueueFamily : graphicsQueueFamily;
    }

    /** Effective compute queue index (falls back to graphics queue index when unified). */
    public int effectiveComputeQueueIndex() {
        return computeQueue != 0L ? computeQueueIndex : graphicsQueueIndex;
    }
}
