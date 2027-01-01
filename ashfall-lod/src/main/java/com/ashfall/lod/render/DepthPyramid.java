package com.ashfall.lod.render;

import com.ashfall.lod.vk.ShaderCompiler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkClearColorValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.lwjgl.vulkan.VkSamplerCreateInfo;

import java.io.IOException;
import java.nio.LongBuffer;
import java.util.Map;

/**
 * The depth of the picture in ever smaller sizes. Each texel holds the farthest depth of the area it stands for, so one look at
 * a few texels tells whether a box lies behind everything there. Level n has the size of the picture divided by 2^(n + 1), rounded up.
 */
final class DepthPyramid implements AutoCloseable {

    /** Levels that one run of the shader makes. */
    private static final int STEP = 4;
    /** Enough for a picture of 16384 pixels. */
    private static final int MOST_LEVELS = 14;

    private static final class Image {
        int width;
        int height;
        int levels;
        long image;
        long memory;
        long view;
        final long[] levelViews = new long[MOST_LEVELS];
    }

    private final VulkanAccess access;
    private final ComputeShaders shaders;
    private final long fromDepth;
    private final long fromLevel;
    private final long sampler;
    private @Nullable Image image;

    DepthPyramid(VulkanAccess access, ShaderCompiler compiler) throws IOException {
        this.access = access;
        this.shaders = new ComputeShaders(access, compiler, VK12.VK_SHADER_STAGE_COMPUTE_BIT, new int[] {VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,
                VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE});
        this.fromDepth = shaders.load("compute/depth_pyramid.comp", Map.of());
        this.fromLevel = shaders.load("compute/depth_pyramid.comp", Map.of("FROM_LEVEL", "1"));
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.mallocLong(1);
            int edge = VK12.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            VulkanAccess.check(VK12.vkCreateSampler(access.vk(), VkSamplerCreateInfo.calloc(stack).sType$Default().magFilter(VK12.VK_FILTER_NEAREST)
                    .minFilter(VK12.VK_FILTER_NEAREST).addressModeU(edge).addressModeV(edge).addressModeW(edge).maxLod(VK12.VK_LOD_CLAMP_NONE), null, out));
            sampler = out.get(0);
        }
    }

    ComputeShaders.Input input() {
        return ComputeShaders.Input.picture(image.view, sampler);
    }

    static int levels(int width, int height) {
        return Math.clamp(32 - Integer.numberOfLeadingZeros(Math.max(width, height) - 1), 1, MOST_LEVELS);
    }

    /** Makes the image ready for a picture of this size. Call before {@link #input}. */
    void resize(VkCommandBuffer commands, int width, int height) {
        if (image != null && image.width == width && image.height == height) {
            return;
        }
        release();
        Image next = new Image();
        next.width = width;
        next.height = height;
        next.levels = levels(width, height);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default().imageType(VK12.VK_IMAGE_TYPE_2D).format(VK12.VK_FORMAT_R32_SFLOAT)
                    .mipLevels(next.levels).arrayLayers(1).samples(VK12.VK_SAMPLE_COUNT_1_BIT).tiling(VK12.VK_IMAGE_TILING_OPTIMAL)
                    .usage(VK12.VK_IMAGE_USAGE_STORAGE_BIT | VK12.VK_IMAGE_USAGE_SAMPLED_BIT | VK12.VK_IMAGE_USAGE_TRANSFER_DST_BIT);
            // A power of two, so that no level loses its last row to rounding.
            info.extent().set(Math.max(1, roundUp(width) / 2), Math.max(1, roundUp(height) / 2), 1);
            LongBuffer out = stack.mallocLong(1);
            PointerBuffer memory = stack.mallocPointer(1);
            VulkanAccess.check(Vma.vmaCreateImage(access.device().vma(), info, VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE),
                    out, memory, null));
            next.image = out.get(0);
            next.memory = memory.get(0);
            next.view = view(stack, next.image, 0, next.levels);
            for (int i = 0; i < next.levels; i++) {
                next.levelViews[i] = view(stack, next.image, i, 1);
            }
            VkImageMemoryBarrier.Buffer ready = VkImageMemoryBarrier.calloc(1, stack).sType$Default().oldLayout(VK12.VK_IMAGE_LAYOUT_UNDEFINED)
                    .newLayout(VK12.VK_IMAGE_LAYOUT_GENERAL).dstAccessMask(VK12.VK_ACCESS_MEMORY_READ_BIT | VK12.VK_ACCESS_MEMORY_WRITE_BIT)
                    .srcQueueFamilyIndex(VK12.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK12.VK_QUEUE_FAMILY_IGNORED).image(next.image);
            ready.subresourceRange().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).levelCount(next.levels).layerCount(1);
            VK12.vkCmdPipelineBarrier(commands, VK12.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, ready);
            // The picture does not reach the edge of the image. Out there every level says "close", which changes no minimum.
            VkClearColorValue close = VkClearColorValue.calloc(stack);
            close.float32(0, 1f);
            VK12.vkCmdClearColorImage(commands, next.image, VK12.VK_IMAGE_LAYOUT_GENERAL, close, ready.subresourceRange());
            VulkanAccess.barrier(commands);
        }
        image = next;
    }

    private static int roundUp(int size) {
        return size <= 1 ? 1 : Integer.highestOneBit(size - 1) * 2;
    }

    private long view(MemoryStack stack, long of, int level, int levels) {
        VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default().image(of).viewType(VK12.VK_IMAGE_VIEW_TYPE_2D).format(VK12.VK_FORMAT_R32_SFLOAT);
        info.subresourceRange().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(level).levelCount(levels).layerCount(1);
        LongBuffer out = stack.mallocLong(1);
        VulkanAccess.check(VK12.vkCreateImageView(access.vk(), info, null, out));
        return out.get(0);
    }

    /** Fills all levels. Outside of a render pass, and with everything before finished. */
    void build(VkCommandBuffer commands, GpuTextureView depth) {
        shaders.newFrame();
        long source = ((VulkanGpuTextureView) depth).vkImageView();
        for (int first = 0; first < image.levels; first += STEP) {
            ComputeShaders.Input[] inputs = new ComputeShaders.Input[1 + STEP];
            inputs[0] = ComputeShaders.Input.picture(source, sampler);
            for (int i = 0; i < STEP; i++) {
                // The shader has four outputs. Past the end it writes the same value into the last level again, which is a single texel.
                inputs[1 + i] = ComputeShaders.Input.picture(image.levelViews[Math.min(first + i, image.levels - 1)], 0);
            }
            int covered = 1 << first + STEP;
            shaders.run(commands, first == 0 ? fromDepth : fromLevel, shaders.inputs(inputs), (image.width + covered - 1) / covered, (image.height + covered - 1) / covered);
            VulkanAccess.barrier(commands);
            source = image.levelViews[Math.min(first + STEP, image.levels) - 1];
        }
    }

    private void release() {
        if (image == null) {
            return;
        }
        Image old = image;
        image = null;
        access.afterUse(() -> {
            VK12.vkDestroyImageView(access.vk(), old.view, null);
            for (int i = 0; i < old.levels; i++) {
                VK12.vkDestroyImageView(access.vk(), old.levelViews[i], null);
            }
            Vma.vmaDestroyImage(access.device().vma(), old.image, old.memory);
        });
    }

    @Override
    public void close() {
        release();
        shaders.close();
        access.afterUse(() -> VK12.vkDestroySampler(access.vk(), sampler, null));
    }
}
