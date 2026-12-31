package com.ashfall.terrain.gpu;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

import org.lwjgl.PointerBuffer;
import org.lwjgl.opencl.CL10;
import org.lwjgl.opencl.CL11;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * One OpenCL device with one context and one queue: the base of Terra's GPU worldgen kernels.
 *
 * <p>Rules that make a kernel's answer equal Java's, bit for bit (see {@code noise2.cl}): the program is built with
 * {@link #PARITY_OPTIONS} and the source turns FMA contraction off. Nothing here is loaded unless the GPU option is on, and {@link #open()} returns
 * null (never throws) when there is no usable device, so callers fall back to the CPU.
 *
 * <p>This class is the only place that touches LWJGL's OpenCL binding. It is a {@code compileOnly} dependency, so code outside {@code com.ashfall.terrain.gpu}
 * must not reference it directly and must treat a {@link NoClassDefFoundError} as "no GPU".
 */
public final class GpuDevice implements AutoCloseable {

    /** Correctly rounded float divide and sqrt: OpenCL otherwise allows 2.5 ulp, Java never errs. */
    public static final String PARITY_OPTIONS = "-cl-fp32-correctly-rounded-divide-sqrt";

    /**
     * Every call into the OpenCL driver from the worldgen services runs under this one lock. Drivers differ in how well they take several contexts and queues being
     * used from several threads at once (pocl's kernel cache races and takes the JVM down; a real fill on an AMD card died with heap corruption two seconds in),
     * and the GPU is one device anyway: the kernels still run in parallel on it, only the host calls take turns. Always the innermost lock.
     */
    public static final Object GPU_LOCK = new Object();

    private final long device;
    private final long context;
    private final long queue;
    private final GpuCard card;
    private boolean shared;
    private static GpuDevice sharedDevice;
    private static boolean sharedTried;

    /**
     * One device (context and queue) for all the worldgen services, opened on first use and kept for the life of the process: {@link #close} on it does nothing.
     * Several SeedGen workers can each own a terrain and so a set of kernels; they share the context instead of opening one each. Null when there is no usable GPU.
     */
    public static GpuDevice shared() {
        synchronized (GPU_LOCK) {
            if (!sharedTried) {
                sharedTried = true;
                sharedDevice = open();
                if (sharedDevice != null) sharedDevice.shared = true;
            }
            return sharedDevice;
        }
    }

    private GpuDevice(long device, long context, long queue, GpuCard card) {
        this.device = device;
        this.context = context;
        this.queue = queue;
        this.card = card;
    }

    /** The best graphics card for the work (see {@link GpuCard#compareTo}), or null when there is none (no driver, no device, no binding). Never throws. */
    public static GpuDevice open() {
        synchronized (GPU_LOCK) {
            return openLocked();
        }
    }

    private record Found(long platform, long device, GpuCard card) {}

    private static List<Found> found = List.of();

    /** the graphics cards the last {@link #open} saw, best first */
    public static List<GpuCard> cards() {
        synchronized (GPU_LOCK) {
            return found.stream().map(Found::card).toList();
        }
    }

    private static GpuDevice openLocked() {
        try {
            found = findCards();
            for (Found each : found) {
                if (!each.card.doubles()) break; // the rest cannot do it either
                GpuDevice device = openCard(each);
                if (device != null) return device;
            }
        } catch (Throwable t) {
            return null; // binding or natives missing
        }
        return null;
    }

    /** {@code -Dterra.gpu.anyDevice=true} also takes an OpenCL driver that runs on the processor, so that the kernels can be tested on a machine without a card */
    private static final long KIND = Boolean.getBoolean("com.ashfall.terrain.gpu.anyDevice") ? CL10.CL_DEVICE_TYPE_ALL : CL10.CL_DEVICE_TYPE_GPU;

    private static List<Found> findCards() {
        List<Found> cards = new ArrayList<>();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer count = stack.mallocInt(1);
            if (CL10.clGetPlatformIDs(null, count) != CL10.CL_SUCCESS || count.get(0) == 0) return cards;
            PointerBuffer platforms = stack.mallocPointer(count.get(0));
            if (CL10.clGetPlatformIDs(platforms, (IntBuffer) null) != CL10.CL_SUCCESS) return cards;
            for (int i = 0; i < platforms.capacity(); i++) {
                long platform = platforms.get(i);
                if (CL10.clGetDeviceIDs(platform, KIND, null, count) != CL10.CL_SUCCESS || count.get(0) == 0) continue;
                PointerBuffer devices = stack.mallocPointer(count.get(0));
                if (CL10.clGetDeviceIDs(platform, KIND, devices, (IntBuffer) null) != CL10.CL_SUCCESS) continue;
                for (int d = 0; d < devices.capacity(); d++) cards.add(new Found(platform, devices.get(d), card(devices.get(d))));
            }
        }
        cards.sort(Comparator.comparing(Found::card));
        return List.copyOf(cards);
    }

    private static GpuCard card(long device) {
        String extensions = text(device, CL10.CL_DEVICE_EXTENSIONS);
        String name = text(device, CL10.CL_DEVICE_NAME).trim();
        // AMD's CL_DEVICE_NAME is the chip ("gfx1201"); the name on the box is in an extension of its own
        if (extensions.contains("cl_amd_device_attribute_query")) {
            String board = text(device, 0x4038 /* CL_DEVICE_BOARD_NAME_AMD */).trim();
            if (!board.isEmpty()) name = board;
        }
        return new GpuCard(name, GpuCard.Maker.of((int) number(device, CL10.CL_DEVICE_VENDOR_ID, 4), text(device, CL10.CL_DEVICE_VENDOR).trim()),
                (int) number(device, CL10.CL_DEVICE_MAX_COMPUTE_UNITS, 4), (int) number(device, CL10.CL_DEVICE_MAX_CLOCK_FREQUENCY, 4),
                number(device, CL10.CL_DEVICE_GLOBAL_MEM_SIZE, 8) >> 20, number(device, CL11.CL_DEVICE_HOST_UNIFIED_MEMORY, 4) == 0L,
                extensions.contains("cl_khr_fp64") || extensions.contains("cl_amd_fp64"));
    }

    private static GpuDevice openCard(Found chosen) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer props = stack.mallocPointer(3);
            props.put(0, CL10.CL_CONTEXT_PLATFORM).put(1, chosen.platform).put(2, 0);
            IntBuffer err = stack.mallocInt(1);
            long context = CL10.clCreateContext(props, chosen.device, null, 0L, err);
            if (err.get(0) != CL10.CL_SUCCESS) return null;
            long queue = CL10.clCreateCommandQueue(context, chosen.device, 0L, err);
            if (err.get(0) != CL10.CL_SUCCESS) {
                CL10.clReleaseContext(context);
                return null;
            }
            return new GpuDevice(chosen.device, context, queue, chosen.card);
        }
    }

    /** a number the driver knows about the device, 0 when it does not */
    private static long number(long device, int what, int bytes) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer out = stack.calloc(8, 8);
            out.limit(bytes);
            if (CL10.clGetDeviceInfo(device, what, out, null) != CL10.CL_SUCCESS) return 0L;
            return bytes == 4 ? Integer.toUnsignedLong(out.getInt(0)) : out.getLong(0);
        }
    }

    private static String text(long device, int what) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer size = stack.mallocPointer(1);
            if (CL10.clGetDeviceInfo(device, what, (ByteBuffer) null, size) != CL10.CL_SUCCESS || size.get(0) <= 1L) return "";
            ByteBuffer out = MemoryUtil.memAlloc((int) size.get(0));
            try {
                return CL10.clGetDeviceInfo(device, what, out, null) != CL10.CL_SUCCESS ? "" : MemoryUtil.memUTF8(out, (int) size.get(0) - 1);
            } finally {
                MemoryUtil.memFree(out);
            }
        }
    }

    public String name() {
        return this.card.name();
    }

    public GpuCard card() {
        return this.card;
    }

    public long context() {
        return this.context;
    }

    public long queue() {
        return this.queue;
    }

    /** Reads a text resource from the jar (the kernel sources). */
    public static String loadSource(String resource) {
        try (InputStream in = GpuDevice.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("missing kernel resource " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read kernel resource " + resource, e);
        }
    }

    /** Builds a program; throws with the driver's build log when the source does not compile. */
    public long buildProgram(String source) {
        synchronized (GPU_LOCK) {
            return buildProgramLocked(source);
        }
    }

    /** programs by source on this device, each held once by this map: a second terrain asking for the same kernels gets the program that is built, not another build (a build takes seconds and drivers do not like many at once) */
    private final Map<String, Long> programs = new HashMap<>();

    private long buildProgramLocked(String source) {
        Long known = this.programs.get(source);
        if (known != null) {
            check(CL10.clRetainProgram(known), "clRetainProgram");
            return known;
        }
        long program = buildNewProgram(source);
        check(CL10.clRetainProgram(program), "clRetainProgram(cache)");
        this.programs.put(source, program);
        return program;
    }

    private long buildNewProgram(String source) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long program = CL10.clCreateProgramWithSource(this.context, source, err);
            check(err.get(0), "clCreateProgramWithSource");
            int rc = CL10.clBuildProgram(program, this.device, PARITY_OPTIONS, null, 0L);
            if (rc != CL10.CL_SUCCESS) throw new IllegalStateException("clBuildProgram failed (" + rc + "):\n" + buildLog(stack, program));
            return program;
        }
    }

    private String buildLog(MemoryStack stack, long program) {
        PointerBuffer size = stack.mallocPointer(1);
        CL10.clGetProgramBuildInfo(program, this.device, CL10.CL_PROGRAM_BUILD_LOG, (ByteBuffer) null, size);
        ByteBuffer log = stack.malloc(Math.max(1, (int) size.get(0)));
        CL10.clGetProgramBuildInfo(program, this.device, CL10.CL_PROGRAM_BUILD_LOG, log, null);
        return MemoryUtil.memUTF8(log, Math.max(0, (int) size.get(0) - 1));
    }

    public long createKernel(long program, String kernelName) {
        synchronized (GPU_LOCK) {
            return createKernelLocked(program, kernelName);
        }
    }

    private long createKernelLocked(long program, String kernelName) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long kernel = CL10.clCreateKernel(program, kernelName, err);
            check(err.get(0), "clCreateKernel(" + kernelName + ")");
            return kernel;
        }
    }

    // ---- buffers: a tile needs about twenty of them for a moment, always the same sizes, and making one takes a driver longer than filling it

    private static final int SMALLEST_BUFFER = 4096;
    /** what may lie around unused */
    private static final long SPARE_BYTES = 64L << 20;
    private final Map<Long, ArrayDeque<Long>> spare = new HashMap<>();
    private final Map<Long, Long> sizes = new HashMap<>();
    private long spareBytes;

    /** A device buffer holding a copy of {@code data}, for a kernel to read. */
    public long readOnlyBuffer(ByteBuffer data) {
        long buffer = this.writeOnlyBuffer(data.remaining());
        check(CL10.clEnqueueWriteBuffer(this.queue, buffer, true, 0L, data, null, null), "clEnqueueWriteBuffer");
        return buffer;
    }

    /** A device buffer of at least this many bytes with anything in it, for a kernel to write. */
    public long writeOnlyBuffer(long bytes) {
        long size = Math.max(SMALLEST_BUFFER, Long.highestOneBit(Math.max(1L, bytes - 1L)) << 1);
        synchronized (this.spare) {
            ArrayDeque<Long> free = this.spare.get(size);
            if (free != null && !free.isEmpty()) {
                this.spareBytes -= size;
                return free.pop();
            }
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long buffer = CL10.clCreateBuffer(this.context, CL10.CL_MEM_READ_WRITE, size, err);
            check(err.get(0), "clCreateBuffer");
            synchronized (this.spare) {
                this.sizes.put(buffer, size);
            }
            return buffer;
        }
    }

    /** Gives a buffer back. The queue works in order, so whoever gets it next writes to it after everything asked for so far has read it. */
    public void release(long mem) {
        synchronized (this.spare) {
            Long size = this.sizes.get(mem);
            if (size != null && this.spareBytes + size <= SPARE_BYTES) {
                this.spare.computeIfAbsent(size, s -> new ArrayDeque<>()).push(mem);
                this.spareBytes += size;
                return;
            }
            this.sizes.remove(mem);
        }
        CL10.clReleaseMemObject(mem);
    }

    // ---- running

    /** work groups below this say nothing about a size's speed */
    private static final int WORTH_MEASURING = 16384;
    private static final int ROUNDS = 3;
    private final Map<Long, GroupSize> groupSizes = new HashMap<>();

    /**
     * How many columns the card should take as one group. The driver's own choice is often poor for a kernel this long, and the best one differs from card to card, so the first real
     * runs of a kernel are timed with each size that fits and the fastest is kept. The size changes nothing about the numbers: no column looks at another one.
     */
    private static final class GroupSize {
        final int[] sizes;
        final long[] best;
        int runs;
        int chosen = -1;

        GroupSize(int[] sizes) {
            this.sizes = sizes;
            this.best = new long[sizes.length];
            java.util.Arrays.fill(this.best, Long.MAX_VALUE);
        }

        /** the size to measure next, or -1 when all have been */
        int next() {
            return this.runs < this.sizes.length * ROUNDS ? this.runs % this.sizes.length : -1;
        }

        void measured(int which, long nanos) {
            this.best[which] = Math.min(this.best[which], nanos);
            if (++this.runs < this.sizes.length * ROUNDS) return;
            this.chosen = 0;
            for (int i = 1; i < this.sizes.length; i++) if (this.best[i] < this.best[this.chosen]) this.chosen = i;
        }
    }

    private GroupSize groupSize(long kernel) {
        return this.groupSizes.computeIfAbsent(kernel, k -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer out = stack.callocPointer(1);
                int most = CL10.clGetKernelWorkGroupInfo(k, this.device, CL10.CL_KERNEL_WORK_GROUP_SIZE, out, null) == CL10.CL_SUCCESS ? (int) out.get(0) : 0;
                out.put(0, 0L);
                int step = CL10.clGetKernelWorkGroupInfo(k, this.device, CL11.CL_KERNEL_PREFERRED_WORK_GROUP_SIZE_MULTIPLE, out, null) == CL10.CL_SUCCESS ? (int) out.get(0) : 0;
                java.util.stream.IntStream sizes = java.util.stream.IntStream.of(0); // 0: the driver chooses
                if (step > 1) sizes = java.util.stream.IntStream.concat(sizes, java.util.stream.IntStream.iterate(step, size -> size <= Math.min(most, 512), size -> size * 2));
                return new GroupSize(sizes.toArray());
            }
        });
    }

    public void run(long kernel, int globalSize) {
        GroupSize sizes = globalSize < WORTH_MEASURING ? null : this.groupSize(kernel);
        int measured = sizes == null || sizes.sizes.length < 2 ? -1 : sizes.next();
        int size = sizes == null ? 0 : sizes.sizes[measured >= 0 ? measured : Math.max(0, sizes.chosen)];
        if (size > 0 && globalSize % size != 0) {
            size = 0;
            measured = -1;
        }
        long started = 0L;
        if (measured >= 0) {
            check(CL10.clFinish(this.queue), "clFinish");
            started = System.nanoTime();
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer global = stack.mallocPointer(1).put(0, globalSize);
            PointerBuffer local = size == 0 ? null : stack.mallocPointer(1).put(0, size);
            check(CL10.clEnqueueNDRangeKernel(this.queue, kernel, 1, null, global, local, null, null), "clEnqueueNDRangeKernel");
        }
        if (measured >= 0) {
            check(CL10.clFinish(this.queue), "clFinish");
            sizes.measured(measured, System.nanoTime() - started);
        }
    }

    /** Waits for everything asked for so far and copies the start of a buffer into {@code out}. */
    public void read(long buffer, ByteBuffer out) {
        if (!this.card.maker().driverSpins) {
            check(CL10.clEnqueueReadBuffer(this.queue, buffer, true, 0, out, null, null), "clEnqueueReadBuffer");
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer event = stack.mallocPointer(1);
            check(CL10.clEnqueueReadBuffer(this.queue, buffer, false, 0, out, null, event), "clEnqueueReadBuffer");
            try {
                check(CL10.clFlush(this.queue), "clFlush");
                IntBuffer state = stack.mallocInt(1);
                for (long pause = 20_000L; ; pause = Math.min(pause * 2L, 200_000L)) {
                    check(CL10.clGetEventInfo(event.get(0), CL10.CL_EVENT_COMMAND_EXECUTION_STATUS, state, null), "clGetEventInfo");
                    if (state.get(0) == CL10.CL_COMPLETE) return;
                    check(Math.min(0, state.get(0)), "a kernel");
                    LockSupport.parkNanos(pause);
                }
            } catch (RuntimeException e) {
                CL10.clFinish(this.queue); // out belongs to the caller again after this
                throw e;
            } finally {
                CL10.clReleaseEvent(event.get(0));
            }
        }
    }

    /** Forgets a kernel; its handle may come back for another one. */
    public void releaseKernel(long kernel) {
        this.groupSizes.remove(kernel);
        CL10.clReleaseKernel(kernel);
    }

    public void setArgs(long kernel, long... buffersThenNothing) {
        for (int i = 0; i < buffersThenNothing.length; i++) check(CL10.clSetKernelArg1p(kernel, i, buffersThenNothing[i]), "clSetKernelArg1p(" + i + ")");
    }

    public void setIntArg(long kernel, int index, int value) {
        check(CL10.clSetKernelArg1i(kernel, index, value), "clSetKernelArg1i(" + index + ")");
    }

    public static void check(int code, String what) {
        if (code != CL10.CL_SUCCESS) throw new IllegalStateException(what + " failed with OpenCL error " + code);
    }

    @Override
    public void close() {
        if (this.shared) return;
        for (long program : this.programs.values()) CL10.clReleaseProgram(program);
        this.programs.clear();
        synchronized (this.spare) {
            for (ArrayDeque<Long> free : this.spare.values()) for (long mem : free) CL10.clReleaseMemObject(mem);
            this.spare.clear();
            this.spareBytes = 0L;
        }
        CL10.clReleaseCommandQueue(this.queue);
        CL10.clReleaseContext(this.context);
    }
}
