package com.ashfall.lod.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;

import java.nio.LongBuffer;

/** A buffer like those of the game, which compute shaders can read and write as well. */
final class StorageBuffer extends VulkanGpuBuffer {

    private final VulkanAccess access;
    private final long allocation;
    private boolean closed;

    /** @param usage as for the game's own buffers */
    StorageBuffer(VulkanAccess access, int usage, long size) {
        long buffer;
        long memory;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer outBuffer = stack.mallocLong(1);
            PointerBuffer outMemory = stack.mallocPointer(1);
            VulkanAccess.check(Vma.vmaCreateBuffer(access.device().vma(),
                    VkBufferCreateInfo.calloc(stack).sType$Default().size(size).sharingMode(VK12.VK_SHARING_MODE_EXCLUSIVE)
                            .usage(VulkanConst.bufferUsageToVk(usage | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC) | VK12.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT),
                    VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE), outBuffer, outMemory, null));
            buffer = outBuffer.get(0);
            memory = outMemory.get(0);
        }
        super(buffer, usage | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, size);
        this.access = access;
        this.allocation = memory;
    }

    @Override
    public void destroy() {
        Vma.vmaDestroyBuffer(access.device().vma(), vkBuffer(), allocation);
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            access.afterUse(this::destroy);
        }
    }

    @Override
    public GpuBufferSlice.MappedView map(long offset, long length, boolean read, boolean write) {
        throw new UnsupportedOperationException("This buffer only exists on the graphics card");
    }
}
