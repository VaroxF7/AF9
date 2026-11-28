package novigen.gpu;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

import org.lwjgl.PointerBuffer;
import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * One OpenCL device with one context and one queue: the base of Novigen's GPU worldgen kernels.
 *
 * <p>Rules that make a kernel's answer equal Java's, bit for bit (see {@code noise2.cl}): the program is built with
 * {@link #PARITY_OPTIONS} and the source turns FMA contraction off. Nothing here is loaded unless the GPU option is on, and {@link #open()} returns
 * null (never throws) when there is no usable device, so callers fall back to the CPU.
 *
 * <p>This class is the only place that touches LWJGL's OpenCL binding. It is a {@code compileOnly} dependency, so code outside {@code novigen.gpu}
 * must not reference it directly and must treat a {@link NoClassDefFoundError} as "no GPU".
 */
public final class GpuDevice implements AutoCloseable {

    /** Correctly rounded float divide and sqrt: OpenCL otherwise allows 2.5 ulp, Java never errs. */
    public static final String PARITY_OPTIONS = "-cl-fp32-correctly-rounded-divide-sqrt";

    private final long platform;
    private final long device;
    private final long context;
    private final long queue;
    private final String name;

    private GpuDevice(long platform, long device, long context, long queue, String name) {
        this.platform = platform;
        this.device = device;
        this.context = context;
        this.queue = queue;
        this.name = name;
    }

    /** The first GPU device that exists, or null when there is none (no driver, no device, no binding). Never throws. */
    public static GpuDevice open() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer count = stack.mallocInt(1);
            if (CL10.clGetPlatformIDs(null, count) != CL10.CL_SUCCESS || count.get(0) == 0) return null;
            PointerBuffer platforms = stack.mallocPointer(count.get(0));
            if (CL10.clGetPlatformIDs(platforms, (IntBuffer) null) != CL10.CL_SUCCESS) return null;
            for (int i = 0; i < platforms.capacity(); i++) {
                long platform = platforms.get(i);
                if (CL10.clGetDeviceIDs(platform, CL10.CL_DEVICE_TYPE_GPU, null, count) != CL10.CL_SUCCESS || count.get(0) == 0) continue;
                PointerBuffer devices = stack.mallocPointer(count.get(0));
                if (CL10.clGetDeviceIDs(platform, CL10.CL_DEVICE_TYPE_GPU, devices, (IntBuffer) null) != CL10.CL_SUCCESS) continue;
                long device = devices.get(0);
                PointerBuffer props = stack.mallocPointer(3);
                props.put(0, CL10.CL_CONTEXT_PLATFORM).put(1, platform).put(2, 0);
                IntBuffer err = stack.mallocInt(1);
                long context = CL10.clCreateContext(props, device, null, 0L, err);
                if (err.get(0) != CL10.CL_SUCCESS) continue;
                long queue = CL10.clCreateCommandQueue(context, device, 0L, err);
                if (err.get(0) != CL10.CL_SUCCESS) {
                    CL10.clReleaseContext(context);
                    continue;
                }
                return new GpuDevice(platform, device, context, queue, deviceName(stack, device));
            }
        } catch (Throwable t) {
            return null; // binding or natives missing
        }
        return null;
    }

    private static String deviceName(MemoryStack stack, long device) {
        PointerBuffer size = stack.mallocPointer(1);
        CL10.clGetDeviceInfo(device, CL10.CL_DEVICE_NAME, (ByteBuffer) null, size);
        ByteBuffer buf = stack.malloc((int) size.get(0));
        CL10.clGetDeviceInfo(device, CL10.CL_DEVICE_NAME, buf, null);
        return MemoryUtil.memUTF8(buf, (int) size.get(0) - 1);
    }

    public String name() {
        return this.name;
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
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long kernel = CL10.clCreateKernel(program, kernelName, err);
            check(err.get(0), "clCreateKernel(" + kernelName + ")");
            return kernel;
        }
    }

    /** A read-only device buffer holding a copy of {@code data}. */
    public long readOnlyBuffer(ByteBuffer data) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long buffer = CL10.clCreateBuffer(this.context, CL10.CL_MEM_READ_ONLY | CL10.CL_MEM_COPY_HOST_PTR, data, err);
            check(err.get(0), "clCreateBuffer(read)");
            return buffer;
        }
    }

    public long writeOnlyBuffer(long bytes) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer err = stack.mallocInt(1);
            long buffer = CL10.clCreateBuffer(this.context, CL10.CL_MEM_WRITE_ONLY, bytes, err);
            check(err.get(0), "clCreateBuffer(write)");
            return buffer;
        }
    }

    public void run(long kernel, int globalSize) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer global = stack.mallocPointer(1).put(0, globalSize);
            check(CL10.clEnqueueNDRangeKernel(this.queue, kernel, 1, null, global, null, null, null), "clEnqueueNDRangeKernel");
        }
    }

    /** Blocking read of a whole buffer into {@code out}. */
    public void read(long buffer, ByteBuffer out) {
        check(CL10.clEnqueueReadBuffer(this.queue, buffer, true, 0, out, null, null), "clEnqueueReadBuffer");
    }

    public void setArgs(long kernel, long... buffersThenNothing) {
        for (int i = 0; i < buffersThenNothing.length; i++) check(CL10.clSetKernelArg1p(kernel, i, buffersThenNothing[i]), "clSetKernelArg1p(" + i + ")");
    }

    public void setIntArg(long kernel, int index, int value) {
        check(CL10.clSetKernelArg1i(kernel, index, value), "clSetKernelArg1i(" + index + ")");
    }

    public void release(long mem) {
        CL10.clReleaseMemObject(mem);
    }

    public static void check(int code, String what) {
        if (code != CL10.CL_SUCCESS) throw new IllegalStateException(what + " failed with OpenCL error " + code);
    }

    @Override
    public void close() {
        CL10.clReleaseCommandQueue(this.queue);
        CL10.clReleaseContext(this.context);
    }
}
