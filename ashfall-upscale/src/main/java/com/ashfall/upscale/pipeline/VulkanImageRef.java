package com.ashfall.upscale.pipeline;

/**
 * Lightweight descriptor for a Vulkan 2D image passed into AMD FidelityFX or NVIDIA Streamline.
 */
public record VulkanImageRef(
        long vkImage,
        long vkImageView,
        long vkDeviceMemory,
        int vkFormat,
        int vkImageLayout,
        int width,
        int height,
        int mipLevels,
        int arrayLayers,
        int usageFlags,
        int createFlags
) {
    public static final VulkanImageRef EMPTY = new VulkanImageRef(0L, 0L, 0L, 0, 0, 0, 0, 0, 0, 0, 0);

    public boolean isPresent() {
        return vkImage != 0L && width > 0 && height > 0;
    }
}
