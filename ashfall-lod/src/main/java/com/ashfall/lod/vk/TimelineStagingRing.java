package com.ashfall.lod.vk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Lock-free-friendly CPU -&gt; GPU staging ring synchronized via {@code VK_KHR_timeline_semaphore}
 * (ZERO {@code vkDeviceWaitIdle} stalls!).
 *
 * <p>Each upload reserves a contiguous slice of the persistent host-visible staging ring and tags
 * it with a monotonically increasing 64-bit timeline semaphore value. Slices are automatically
 * reclaimed once the GPU timeline counter reaches or exceeds their tagged value.
 */
public final class TimelineStagingRing {

    private final int capacityBytes;
    private final int alignment;
    private final ByteBuffer hostMappedBuffer;
    private final long timelineSemaphoreHandle;
    private final LongSupplier gpuCompletedTimelineSupplier;

    private final AtomicLong nextTimelineValue = new AtomicLong(1L);
    private final Deque<PendingSlice> inFlight = new ArrayDeque<>();

    private int headOffset = 0; // next write position
    private int tailOffset = 0; // oldest in-flight start position
    private int usedBytes = 0;

    public TimelineStagingRing(
            int capacityBytes,
            int alignment,
            long timelineSemaphoreHandle,
            LongSupplier gpuCompletedTimelineSupplier
    ) {
        if (capacityBytes <= 0 || alignment <= 0 || (alignment & (alignment - 1)) != 0) {
            throw new IllegalArgumentException("Invalid ring capacity or alignment");
        }
        this.capacityBytes = capacityBytes;
        this.alignment = alignment;
        this.hostMappedBuffer = ByteBuffer.allocateDirect(capacityBytes).order(ByteOrder.LITTLE_ENDIAN);
        this.timelineSemaphoreHandle = timelineSemaphoreHandle;
        this.gpuCompletedTimelineSupplier = gpuCompletedTimelineSupplier;
    }

    /**
     * Reclaims all staging slices whose timeline semaphore value has completed on the GPU.
     *
     * @return number of bytes reclaimed.
     */
    public synchronized int reclaimCompleted() {
        long gpuCompleted = gpuCompletedTimelineSupplier.getAsLong();
        int reclaimed = 0;
        while (!inFlight.isEmpty() && inFlight.peekFirst().timelineValue() <= gpuCompleted) {
            PendingSlice done = inFlight.removeFirst();
            usedBytes -= done.reservedBytes();
            tailOffset = (done.offset() + done.reservedBytes()) % capacityBytes;
            reclaimed += done.reservedBytes();
        }
        if (inFlight.isEmpty()) {
            headOffset = 0;
            tailOffset = 0;
            usedBytes = 0;
        }
        return reclaimed;
    }

    /**
     * Reserves a contiguous aligned slice in the staging ring without ever blocking or calling
     * {@code vkDeviceWaitIdle}. Returns {@code null} if ring is temporarily saturated (caller
     * retries next frame once timeline advances).
     */
    public synchronized StagingReservation tryReserve(int requestedBytes) {
        reclaimCompleted();
        if (requestedBytes <= 0) {
            throw new IllegalArgumentException("requestedBytes must be > 0");
        }
        int alignedSize = alignUp(requestedBytes, alignment);
        if (alignedSize > capacityBytes) {
            throw new IllegalArgumentException("Upload " + alignedSize + " exceeds ring capacity " + capacityBytes);
        }

        // Check contiguous space at end of ring; wrap to 0 if needed
        int start = headOffset;
        int paddingAtWrap = 0;
        if (start + alignedSize > capacityBytes) {
            paddingAtWrap = capacityBytes - start;
            start = 0;
        }

        int totalNeeded = alignedSize + paddingAtWrap;
        if (usedBytes + totalNeeded > capacityBytes) {
            return null; // Back-pressure: wait for GPU timeline semaphore instead of stalling!
        }

        long timelineVal = nextTimelineValue.getAndIncrement();
        if (paddingAtWrap > 0) {
            inFlight.addLast(new PendingSlice(headOffset, paddingAtWrap, timelineVal));
            usedBytes += paddingAtWrap;
        }
        inFlight.addLast(new PendingSlice(start, alignedSize, timelineVal));
        usedBytes += alignedSize;
        headOffset = (start + alignedSize) % capacityBytes;

        ByteBuffer slice = hostMappedBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        slice.position(start);
        slice.limit(start + requestedBytes);
        return new StagingReservation(start, requestedBytes, timelineVal, slice.slice().order(ByteOrder.LITTLE_ENDIAN));
    }

    public synchronized int usedBytes() { return usedBytes; }
    public int capacityBytes() { return capacityBytes; }
    public long timelineSemaphoreHandle() { return timelineSemaphoreHandle; }
    public long latestSubmittedTimeline() { return nextTimelineValue.get() - 1L; }
    public long gpuCompletedTimeline() { return gpuCompletedTimelineSupplier.getAsLong(); }

    private static int alignUp(int value, int align) {
        return (value + align - 1) & ~(align - 1);
    }

    private record PendingSlice(int offset, int reservedBytes, long timelineValue) {}

    public record StagingReservation(
            int ringByteOffset,
            int byteLength,
            long signalTimelineValue,
            ByteBuffer view
    ) {}
}
