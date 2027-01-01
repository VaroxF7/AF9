package com.ashfall.upscale.pipeline;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.joml.Matrix4f;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

/**
 * Runs {@code motion_vectors.comp}: turns the depth buffer and the camera movement since the last frame into
 * per-pixel motion (previous minus current position, in UV units).
 */
final class MotionVectorPass {

    static final int FLAG_ENTITIES = 4;
    static final int FLAG_HAND_IN_DEPTH = 8;

    /** Layout of the uniform block {@code MotionVectorParams}: two mat4, uvec2, uint, float. */
    private static final int PARAMS_BYTES = 2 * 64 + 16;
    /** Large enough for every GPU's minimum storage buffer offset alignment. */
    private static final int ENTITIES_OFFSET = 256;
    private static final int ENTITIES_BYTES =
            EntityVelocityTracker.HEADER_BYTES + EntityVelocityTracker.MAX_GPU_ENTITIES * EntityVelocityTracker.ENTRY_BYTES;
    private static final int BUFFER_BYTES = ENTITIES_OFFSET + ENTITIES_BYTES;

    private final VulkanDevice device;
    private final ComputePass pass;
    private final long buffer;
    private final long bufferAllocation;
    private final ByteBuffer params = MemoryUtil.memCalloc(PARAMS_BYTES);
    private ByteBuffer entities;

    MotionVectorPass(VulkanDevice device) {
        this.device = device;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
                    .size(BUFFER_BYTES)
                    .usage(VK12.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK12.VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT
                            | VK12.VK_BUFFER_USAGE_TRANSFER_DST_BIT)
                    .sharingMode(VK12.VK_SHARING_MODE_EXCLUSIVE);
            VmaAllocationCreateInfo alloc = VmaAllocationCreateInfo.calloc(stack)
                    .usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
            LongBuffer pBuffer = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.mallocPointer(1);
            StorageImage.check(Vma.vmaCreateBuffer(device.vma(), info, alloc, pBuffer, pAllocation, null),
                    "vmaCreateBuffer");
            this.buffer = pBuffer.get(0);
            this.bufferAllocation = pAllocation.get(0);
        }
        this.pass = new ComputePass(device.vkDevice(),
                ShaderCompiler.compileComputeResource(ShaderCompiler.MOTION_VECTORS_COMP), 0,
                VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,
                VK12.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
                VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,
                VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER);
    }

    void record(VkCommandBuffer cmd, long depthView, StorageImage output, int width, int height,
                Matrix4f currInvViewProj, Matrix4f prevViewProj, EntityVelocityTracker tracker, int flags) {
        params.clear();
        currInvViewProj.get(0, params);
        prevViewProj.get(64, params);
        params.putInt(128, width).putInt(132, height).putInt(136, flags | 1 /* reverse Z */).putFloat(140, 1e-7f);
        entities = tracker.packStd430Buffer(entities);

        VK12.vkCmdUpdateBuffer(cmd, buffer, 0L, params);
        VK12.vkCmdUpdateBuffer(cmd, buffer, ENTITIES_OFFSET, entities);
        ComputePass.fullBarrier(cmd);
        pass.dispatch(cmd, width, height, null,
                ComputePass.Binding.image(depthView),
                ComputePass.Binding.image(output.view()),
                ComputePass.Binding.buffer(buffer, ENTITIES_OFFSET, ENTITIES_BYTES),
                ComputePass.Binding.buffer(buffer, 0L, PARAMS_BYTES));
    }

    void release() {
        pass.release();
        MemoryUtil.memFree(params);
        VulkanRuntime.releaseAfterUse(() -> Vma.vmaDestroyBuffer(device.vma(), buffer, bufferAllocation));
    }
}
