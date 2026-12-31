package com.ashfall.upscale.pipeline;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;

/**
 * The game's live Vulkan device, published by {@code VulkanDeviceMixin}. Null on the OpenGL backend and in
 * unit tests.
 */
public final class VulkanRuntime {

    private static volatile VulkanDevice device;

    private VulkanRuntime() {
    }

    public static void setDevice(VulkanDevice newDevice) {
        device = newDevice;
    }

    public static VulkanDevice device() {
        return device;
    }

    /**
     * Runs {@code release} once the GPU has finished every frame recorded so far. The game's own destroy
     * queue is used, which is also drained before the device goes away on shutdown.
     */
    public static void releaseAfterUse(Runnable release) {
        VulkanDevice current = device;
        if (current == null) {
            release.run();
        } else {
            current.createCommandEncoder().queueForDestroy(release::run);
        }
    }
}
