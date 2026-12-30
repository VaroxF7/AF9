package com.ashfall.lod.vk;

import com.ashfall.lod.core.PackedQuad;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.util.vma.VmaVulkanFunctions;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkBufferDeviceAddressInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkPhysicalDevice;

import java.nio.LongBuffer;
import java.util.BitSet;

/**
 * VMA ({@code org.lwjgl.util.vma}) GPU arena allocator managing packed 8-byte quads in fixed
 * <strong>256-quad blocks</strong> (2,048 bytes per block) with {@code VkBufferDeviceAddress} support.
 *
 * <p>Uses a contiguous block bitmap allocator so uploading/evicting LOD sections never calls
 * {@code vkAllocateMemory} per section and keeps fragmentation bounded.
 */
public final class VmaQuadArena implements AutoCloseable {

    public static final int QUADS_PER_BLOCK = 256;
    public static final int BYTES_PER_BLOCK = QUADS_PER_BLOCK * PackedQuad.BYTES; // 2048 bytes

    private final int totalBlocks;
    private final BitSet allocatedBlocks;
    private int usedBlocks;

    // Native Vulkan / VMA handles (0L when running in dry-run / unit-test mode without a GPU)
    private final VkDevice vkDevice;
    private final long vmaAllocator;
    private final long vkBuffer;
    private final long vmaAllocation;
    private final long bufferDeviceAddress;
    private boolean closed = false;

    /**
     * Dry-run / CPU-side arena model constructor (for headless tests or pre-init allocation tracking).
     */
    public VmaQuadArena(int totalBlocks) {
        if (totalBlocks <= 0) {
            throw new IllegalArgumentException("totalBlocks must be > 0");
        }
        this.totalBlocks = totalBlocks;
        this.allocatedBlocks = new BitSet(totalBlocks);
        this.usedBlocks = 0;
        this.vkDevice = null;
        this.vmaAllocator = 0L;
        this.vkBuffer = 0L;
        this.vmaAllocation = 0L;
        this.bufferDeviceAddress = 0L;
    }

    /**
     * Live Vulkan 1.2 + VMA GPU arena constructor backed by a single device-local SSBO/BDA buffer.
     */
    public VmaQuadArena(
            VkInstance instance,
            VkPhysicalDevice physicalDevice,
            VkDevice device,
            int totalBlocks,
            boolean enableBufferDeviceAddress
    ) {
        if (totalBlocks <= 0) {
            throw new IllegalArgumentException("totalBlocks must be > 0");
        }
        this.totalBlocks = totalBlocks;
        this.allocatedBlocks = new BitSet(totalBlocks);
        this.usedBlocks = 0;
        this.vkDevice = device;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VmaVulkanFunctions vmaFuncs = VmaVulkanFunctions.calloc(stack)
                    .set(instance, device);

            VmaAllocatorCreateInfo allocCreateInfo = VmaAllocatorCreateInfo.calloc(stack)
                    .physicalDevice(physicalDevice)
                    .device(device)
                    .instance(instance)
                    .pVulkanFunctions(vmaFuncs)
                    .vulkanApiVersion(VK12.VK_API_VERSION_1_2)
                    .flags(enableBufferDeviceAddress ? Vma.VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT : 0);

            PointerBuffer pAllocator = stack.mallocPointer(1);
            int res = Vma.vmaCreateAllocator(allocCreateInfo, pAllocator);
            if (res != VK10.VK_SUCCESS) {
                throw new IllegalStateException("vmaCreateAllocator failed with VkResult=" + res);
            }
            this.vmaAllocator = pAllocator.get(0);

            long byteSize = (long) totalBlocks * BYTES_PER_BLOCK;
            int usage = VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
                    | VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT
                    | (enableBufferDeviceAddress ? VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT : 0);

            VkBufferCreateInfo bufInfo = VkBufferCreateInfo.calloc(stack)
                    .sType(VK10.VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO)
                    .size(byteSize)
                    .usage(usage)
                    .sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);

            VmaAllocationCreateInfo vmaAllocInfo = VmaAllocationCreateInfo.calloc(stack)
                    .usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);

            LongBuffer pBuf = stack.mallocLong(1);
            PointerBuffer pAlloc = stack.mallocPointer(1);
            res = Vma.vmaCreateBuffer(vmaAllocator, bufInfo, vmaAllocInfo, pBuf, pAlloc, null);
            if (res != VK10.VK_SUCCESS) {
                Vma.vmaDestroyAllocator(vmaAllocator);
                throw new IllegalStateException("vmaCreateBuffer failed with VkResult=" + res);
            }
            this.vkBuffer = pBuf.get(0);
            this.vmaAllocation = pAlloc.get(0);

            if (enableBufferDeviceAddress) {
                VkBufferDeviceAddressInfo bdaInfo = VkBufferDeviceAddressInfo.calloc(stack)
                        .sType(VK12.VK_STRUCTURE_TYPE_BUFFER_DEVICE_ADDRESS_INFO)
                        .buffer(this.vkBuffer);
                this.bufferDeviceAddress = VK12.vkGetBufferDeviceAddress(device, bdaInfo);
            } else {
                this.bufferDeviceAddress = 0L;
            }
        }
    }

    /**
     * Allocates a contiguous run of 256-quad blocks large enough to hold {@code quadCount} quads.
     *
     * @return an {@link AllocationSlice}, or {@code null} if arena is out of contiguous space.
     */
    public synchronized AllocationSlice allocateQuads(int quadCount) {
        if (quadCount <= 0) {
            throw new IllegalArgumentException("quadCount must be > 0");
        }
        int blocksNeeded = (quadCount + QUADS_PER_BLOCK - 1) / QUADS_PER_BLOCK;
        int runStart = findFreeRun(blocksNeeded);
        if (runStart < 0) {
            return null;
        }
        allocatedBlocks.set(runStart, runStart + blocksNeeded);
        usedBlocks += blocksNeeded;
        return new AllocationSlice(
                runStart,
                blocksNeeded,
                runStart * QUADS_PER_BLOCK,
                (long) runStart * BYTES_PER_BLOCK,
                (long) blocksNeeded * BYTES_PER_BLOCK
        );
    }

    public synchronized void free(AllocationSlice slice) {
        if (slice == null || slice.blockCount() <= 0) {
            return;
        }
        for (int b = slice.firstBlock(); b < slice.firstBlock() + slice.blockCount(); b++) {
            if (allocatedBlocks.get(b)) {
                allocatedBlocks.clear(b);
                usedBlocks--;
            }
        }
    }

    private int findFreeRun(int needed) {
        int candidate = 0;
        while (candidate <= totalBlocks - needed) {
            int nextClear = allocatedBlocks.nextClearBit(candidate);
            if (nextClear > totalBlocks - needed) {
                return -1;
            }
            int nextSet = allocatedBlocks.nextSetBit(nextClear);
            if (nextSet < 0 || nextSet - nextClear >= needed) {
                return nextClear;
            }
            candidate = nextSet + 1;
        }
        return -1;
    }

    public synchronized int usedBlocks() { return usedBlocks; }
    public int totalBlocks() { return totalBlocks; }
    public synchronized long usedBytes() { return (long) usedBlocks * BYTES_PER_BLOCK; }
    public long capacityBytes() { return (long) totalBlocks * BYTES_PER_BLOCK; }
    public long vkBuffer() { return vkBuffer; }
    public long bufferDeviceAddress() { return bufferDeviceAddress; }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (vmaAllocator != 0L) {
            if (vkBuffer != 0L && vmaAllocation != 0L) {
                Vma.vmaDestroyBuffer(vmaAllocator, vkBuffer, vmaAllocation);
            }
            Vma.vmaDestroyAllocator(vmaAllocator);
        }
    }

    public record AllocationSlice(
            int firstBlock,
            int blockCount,
            int firstQuadOffset,
            long byteOffset,
            long byteLength
    ) {}
}
