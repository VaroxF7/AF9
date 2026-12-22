package me.cortex.voxy.seedgen.gpu;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * Finds out while SeedGen works whether the GPU makes it faster on this computer. The GPU takes the noise off the CPU, but the numbers have to go there and back and the
 * threads wait for them, so with a fast CPU it can cost more than it saves. The first squares of terrain are built with the GPU, the next ones without it, and
 * whatever took less time per chunk does the rest. Both give the same terrain.
 */
final class GpuTrial {
    /** squares that are not counted when one of the two starts (kernels and Java code are compiled then), and squares that are */
    private static final int WARM_UP = 16, COUNTED = 40;
    /** what the GPU has to be better by, it is needed for the picture as well */
    private static final double WORTH_IT = 0.95;
    private final AtomicInteger begun = new AtomicInteger();
    private final AtomicInteger finished = new AtomicInteger();
    private final LongAdder[] nanos = {new LongAdder(), new LongAdder()}, chunks = {new LongAdder(), new LongAdder()};
    private volatile Boolean gpuIsFaster;

    /** the number of the square that begins, -1 when it is decided */
    int next() {
        return this.gpuIsFaster != null ? -1 : this.begun.getAndIncrement();
    }

    boolean useGpu(int square) {
        Boolean faster = this.gpuIsFaster;
        return faster != null ? faster : square >= 0 && square < WARM_UP + COUNTED;
    }

    /** @return true when this square decided it */
    boolean took(int square, long nanos, int chunks) {
        int turn = square / (WARM_UP + COUNTED);
        if (square < 0 || turn > 1 || square % (WARM_UP + COUNTED) < WARM_UP) return false;
        this.nanos[turn].add(nanos);
        this.chunks[turn].add(chunks);
        if (this.finished.incrementAndGet() != 2 * COUNTED) return false;
        this.gpuIsFaster = this.millisPerChunk(true) < this.millisPerChunk(false) * WORTH_IT;
        return true;
    }

    double millisPerChunk(boolean gpu) {
        int turn = gpu ? 0 : 1;
        return this.nanos[turn].sum() / 1.0E6 / Math.max(1L, this.chunks[turn].sum());
    }

    /** null until it is known */
    Boolean gpuIsFaster() {
        return this.gpuIsFaster;
    }
}
