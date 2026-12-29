package com.ashfall.lod.vk;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Clean-room bridge borrowing native Vulkan 1.2+ handles from Minecraft 26.4 Blaze3D's
 * {@code com.mojang.blaze3d.vulkan.VulkanBackend} via narrow Mixin accessors.
 *
 * <p>Manages:
 * <ul>
 *   <li>Startup device extension requests ({@code VK_EXT_mesh_shader}, {@code VK_EXT_subgroup_size_control},
 *       {@code VK_KHR_dynamic_rendering}, {@code VK_EXT_descriptor_indexing},
 *       {@code VK_KHR_buffer_device_address}, {@code VK_EXT_sampler_filter_minmax}).</li>
 *   <li>Borrowed handles: {@code VkInstance}, {@code VkPhysicalDevice}, {@code VkDevice},
 *       graphics &amp; transfer {@code VkQueue}s, active color &amp; Reverse-Z depth {@code VkImage}s,
 *       and active frame {@code VkCommandBuffer}.</li>
 * </ul>
 */
public final class Blaze3DVulkanBridge {

    private static final AtomicReference<Blaze3DVulkanBridge> INSTANCE = new AtomicReference<>();

    private final long vkInstance;
    private final long vkPhysicalDevice;
    private final long vkDevice;
    private final long graphicsVkQueue;
    private final int graphicsQueueFamilyIndex;
    private final long transferVkQueue;
    private final int transferQueueFamilyIndex;
    private final VulkanCapabilities capabilities;

    // Per-frame borrowed Blaze3D active targets & command buffer
    private volatile long activeColorVkImage;
    private volatile long activeColorVkImageView;
    private volatile long activeDepthVkImage;
    private volatile long activeDepthVkImageView;
    private volatile long activeVkCommandBuffer;
    private volatile int swapchainWidth;
    private volatile int swapchainHeight;

    public Blaze3DVulkanBridge(
            long vkInstance,
            long vkPhysicalDevice,
            long vkDevice,
            long graphicsVkQueue,
            int graphicsQueueFamilyIndex,
            long transferVkQueue,
            int transferQueueFamilyIndex,
            VulkanCapabilities capabilities
    ) {
        this.vkInstance = vkInstance;
        this.vkPhysicalDevice = vkPhysicalDevice;
        this.vkDevice = vkDevice;
        this.graphicsVkQueue = graphicsVkQueue;
        this.graphicsQueueFamilyIndex = graphicsQueueFamilyIndex;
        this.transferVkQueue = transferVkQueue != 0L ? transferVkQueue : graphicsVkQueue;
        this.transferQueueFamilyIndex = transferVkQueue != 0L ? transferQueueFamilyIndex : graphicsQueueFamilyIndex;
        this.capabilities = capabilities;
    }

    public static void install(Blaze3DVulkanBridge bridge) {
        INSTANCE.set(bridge);
    }

    public static Blaze3DVulkanBridge get() {
        return INSTANCE.get();
    }

    public static void clear() {
        INSTANCE.set(null);
    }

    /**
     * Merges Ashfall LOD's optional Vulkan device extensions into Blaze3D's requested extension list,
     * including ONLY extensions actually advertised by the {@code VkPhysicalDevice}.
     */
    public static List<String> appendDeviceExtensions(
            List<String> blaze3dBaseExtensions,
            Set<String> availablePhysicalDeviceExtensions
    ) {
        Set<String> merged = new LinkedHashSet<>(blaze3dBaseExtensions);
        for (String ext : VulkanCapabilities.REQUESTED_DEVICE_EXTENSIONS) {
            if (availablePhysicalDeviceExtensions.contains(ext)) {
                merged.add(ext);
            }
        }
        return Collections.unmodifiableList(merged.stream().toList());
    }

    public void updateFrameHandles(
            long colorImage,
            long colorImageView,
            long depthImage,
            long depthImageView,
            long commandBuffer,
            int width,
            int height
    ) {
        this.activeColorVkImage = colorImage;
        this.activeColorVkImageView = colorImageView;
        this.activeDepthVkImage = depthImage;
        this.activeDepthVkImageView = depthImageView;
        this.activeVkCommandBuffer = commandBuffer;
        this.swapchainWidth = width;
        this.swapchainHeight = height;
    }

    public long vkInstance() { return vkInstance; }
    public long vkPhysicalDevice() { return vkPhysicalDevice; }
    public long vkDevice() { return vkDevice; }
    public long graphicsVkQueue() { return graphicsVkQueue; }
    public int graphicsQueueFamilyIndex() { return graphicsQueueFamilyIndex; }
    public long transferVkQueue() { return transferVkQueue; }
    public int transferQueueFamilyIndex() { return transferQueueFamilyIndex; }
    public VulkanCapabilities capabilities() { return capabilities; }

    public long activeColorVkImage() { return activeColorVkImage; }
    public long activeColorVkImageView() { return activeColorVkImageView; }
    public long activeDepthVkImage() { return activeDepthVkImage; }
    public long activeDepthVkImageView() { return activeDepthVkImageView; }
    public long activeVkCommandBuffer() { return activeVkCommandBuffer; }
    public int swapchainWidth() { return swapchainWidth; }
    public int swapchainHeight() { return swapchainHeight; }

    public boolean hasLiveVulkanDevice() {
        return vkInstance != 0L && vkPhysicalDevice != 0L && vkDevice != 0L;
    }
}
