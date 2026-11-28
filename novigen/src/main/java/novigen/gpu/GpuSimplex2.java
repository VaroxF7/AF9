package novigen.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import novigen.util.OpenSimplexNoise;

/**
 * {@link OpenSimplexNoise#noise2(float, float)} (the noise {@code NovigenTerrain.computeHeight} samples) for many points at once on the GPU, same tables,
 * same bits. Batches only: a point at a time is slower than the CPU.
 */
public final class GpuSimplex2 implements AutoCloseable {

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long perm2d;
    private final long gradients;

    public GpuSimplex2(GpuDevice gpu, OpenSimplexNoise noise) {
        this.gpu = gpu;
        this.program = gpu.buildProgram(GpuDevice.loadSource("/novigen/gpu/simplex2.cl"));
        this.kernel = gpu.createKernel(this.program, "simplex2_batch");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm()));
        this.perm2d = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm2D()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D()));
    }

    /** {@code out[i] = noise.noise2(xs[i], ys[i])}, computed on the device. */
    public float[] noise2(float[] xs, float[] ys) {
        int n = xs.length;
        if (ys.length != n) throw new IllegalArgumentException("xs and ys differ in length");
        float[] result = new float[n];
        if (n == 0) return result;
        ByteBuffer bx = GpuBuffers.floats(xs);
        ByteBuffer by = GpuBuffers.floats(ys);
        long inX = this.gpu.readOnlyBuffer(bx);
        long inY = this.gpu.readOnlyBuffer(by);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.perm2d, this.gradients, inX, inY, out);
            this.gpu.setIntArg(this.kernel, 6, n);
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            MemoryUtil.memFree(bx);
            MemoryUtil.memFree(by);
            this.gpu.release(inX);
            this.gpu.release(inY);
            this.gpu.release(out);
        }
        return result;
    }

    @Override
    public void close() {
        this.gpu.release(this.perm);
        this.gpu.release(this.perm2d);
        this.gpu.release(this.gradients);
        CL10.clReleaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
