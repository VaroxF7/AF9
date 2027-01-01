package com.ashfall.upscale.pipeline;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;

import java.nio.LongBuffer;

/** Measures how long the upscaling commands really take on the GPU. Results arrive a few frames late. */
final class GpuTimer {

    private static final int RING = 4;

    private final VkDevice device;
    private final long queryPool;
    private final double nanosPerTick;
    private long frames;
    private double lastMs;

    GpuTimer(VkDevice device) {
        this.device = device;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            VK12.vkGetPhysicalDeviceProperties(device.getPhysicalDevice(), properties);
            nanosPerTick = properties.limits().timestampPeriod();
            VkQueryPoolCreateInfo info = VkQueryPoolCreateInfo.calloc(stack).sType$Default()
                    .queryType(VK12.VK_QUERY_TYPE_TIMESTAMP)
                    .queryCount(RING * 2);
            LongBuffer handle = stack.mallocLong(1);
            StorageImage.check(VK12.vkCreateQueryPool(device, info, null, handle), "vkCreateQueryPool");
            queryPool = handle.get(0);
        }
    }

    void begin(VkCommandBuffer cmd) {
        int first = (int) (frames % RING) * 2;
        if (frames >= RING) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                LongBuffer ticks = stack.mallocLong(2);
                int rc = VK12.vkGetQueryPoolResults(device, queryPool, first, 2, ticks, Long.BYTES,
                        VK12.VK_QUERY_RESULT_64_BIT);
                if (rc == VK12.VK_SUCCESS && ticks.get(1) >= ticks.get(0)) {
                    lastMs = (ticks.get(1) - ticks.get(0)) * nanosPerTick / 1_000_000.0;
                }
            }
        }
        VK12.vkCmdResetQueryPool(cmd, queryPool, first, 2);
        VK12.vkCmdWriteTimestamp(cmd, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, queryPool, first);
    }

    void end(VkCommandBuffer cmd) {
        int first = (int) (frames % RING) * 2;
        VK12.vkCmdWriteTimestamp(cmd, VK12.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, queryPool, first + 1);
        frames++;
    }

    double lastMs() {
        return lastMs;
    }

    void release() {
        VulkanRuntime.releaseAfterUse(() -> VK12.vkDestroyQueryPool(device, queryPool, null));
    }
}
