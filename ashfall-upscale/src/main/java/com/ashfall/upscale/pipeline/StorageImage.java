package com.ashfall.upscale.pipeline;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageViewCreateInfo;

import java.nio.LongBuffer;

/**
 * A 2D image compute shaders can write to. The game's own textures are created without storage usage, so the
 * upscaler needs its own. Like all game textures it stays in {@code VK_IMAGE_LAYOUT_GENERAL}.
 */
public final class StorageImage {

    private static final int USAGE = VK12.VK_IMAGE_USAGE_STORAGE_BIT
            | VK12.VK_IMAGE_USAGE_SAMPLED_BIT
            | VK12.VK_IMAGE_USAGE_TRANSFER_SRC_BIT
            | VK12.VK_IMAGE_USAGE_TRANSFER_DST_BIT;

    private final VulkanDevice device;
    private final long image;
    private final long allocation;
    private final long view;
    private final int format;
    private final int width;
    private final int height;
    private boolean initialized;

    public StorageImage(VulkanDevice device, int format, int width, int height) {
        this.device = device;
        this.format = format;
        this.width = width;
        this.height = height;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
                    .imageType(VK12.VK_IMAGE_TYPE_2D)
                    .format(format)
                    .mipLevels(1)
                    .arrayLayers(1)
                    .samples(VK12.VK_SAMPLE_COUNT_1_BIT)
                    .tiling(VK12.VK_IMAGE_TILING_OPTIMAL)
                    .usage(USAGE)
                    .sharingMode(VK12.VK_SHARING_MODE_EXCLUSIVE)
                    .initialLayout(VK12.VK_IMAGE_LAYOUT_UNDEFINED);
            info.extent().set(width, height, 1);
            VmaAllocationCreateInfo alloc = VmaAllocationCreateInfo.calloc(stack)
                    .usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
            LongBuffer pImage = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.mallocPointer(1);
            check(Vma.vmaCreateImage(device.vma(), info, alloc, pImage, pAllocation, null), "vmaCreateImage");
            this.image = pImage.get(0);
            this.allocation = pAllocation.get(0);

            VkImageViewCreateInfo viewInfo = VkImageViewCreateInfo.calloc(stack).sType$Default()
                    .image(image)
                    .viewType(VK12.VK_IMAGE_VIEW_TYPE_2D)
                    .format(format);
            viewInfo.subresourceRange().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
            LongBuffer pView = stack.mallocLong(1);
            int rc = VK12.vkCreateImageView(device.vkDevice(), viewInfo, null, pView);
            if (rc != VK12.VK_SUCCESS) {
                Vma.vmaDestroyImage(device.vma(), image, allocation);
                check(rc, "vkCreateImageView");
            }
            this.view = pView.get(0);
        }
    }

    /** Moves a fresh image out of the undefined layout. Does nothing after the first call. */
    public void prepare(VkCommandBuffer cmd) {
        if (initialized) {
            return;
        }
        initialized = true;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack).sType$Default()
                    .oldLayout(VK12.VK_IMAGE_LAYOUT_UNDEFINED)
                    .newLayout(VK12.VK_IMAGE_LAYOUT_GENERAL)
                    .dstAccessMask(VK12.VK_ACCESS_MEMORY_READ_BIT | VK12.VK_ACCESS_MEMORY_WRITE_BIT)
                    .srcQueueFamilyIndex(VK12.VK_QUEUE_FAMILY_IGNORED)
                    .dstQueueFamilyIndex(VK12.VK_QUEUE_FAMILY_IGNORED)
                    .image(image);
            barrier.subresourceRange().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
            VK12.vkCmdPipelineBarrier(cmd, VK12.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,
                    VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, barrier);
        }
    }

    public VulkanImageRef ref() {
        return new VulkanImageRef(image, view, 0L, format, VK12.VK_IMAGE_LAYOUT_GENERAL,
                width, height, 1, 1, USAGE, 0);
    }

    public long image() {
        return image;
    }

    public long view() {
        return view;
    }

    public boolean matches(int wantedWidth, int wantedHeight) {
        return width == wantedWidth && height == wantedHeight;
    }

    /** Destroys the image once the GPU no longer uses it. */
    public void release() {
        VulkanRuntime.releaseAfterUse(() -> {
            VK12.vkDestroyImageView(device.vkDevice(), view, null);
            Vma.vmaDestroyImage(device.vma(), image, allocation);
        });
    }

    static void check(int result, String call) {
        if (result != VK12.VK_SUCCESS) {
            throw new IllegalStateException(call + " failed with VkResult " + result);
        }
    }
}
