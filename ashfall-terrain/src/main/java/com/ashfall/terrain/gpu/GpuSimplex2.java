package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * {@link OpenSimplexNoise#noise2(float, float)} (the noise {@code TerraTerrain.computeHeight} samples) for many points at once on the GPU, same tables,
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
        this.program = gpu.buildProgram(GpuDevice.loadSource("/ashfall_terrain/gpu/simplex2.cl"));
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

    /**
     * Go/no-go benchmark support: for each column of a {@code width x width} block starting at (wx0, wz0), {@code sum += noise2(wx / scales[k] + offX[k],
     * wz / scales[k] + offZ[k]) * (k + 1)} over all k, in order, on the device. The CPU reference is {@link #cpuColumnSum}.
     */
    public float[] columnSums(float[] scales, float[] offX, float[] offZ, int wx0, int wz0, int width) {
        int count = width * width;
        float[] result = new float[count];
        ByteBuffer bs = GpuBuffers.floats(scales);
        ByteBuffer bx = GpuBuffers.floats(offX);
        ByteBuffer bz = GpuBuffers.floats(offZ);
        long inS = this.gpu.readOnlyBuffer(bs);
        long inX = this.gpu.readOnlyBuffer(bx);
        long inZ = this.gpu.readOnlyBuffer(bz);
        long out = this.gpu.writeOnlyBuffer(4L * count);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * count).order(ByteOrder.nativeOrder());
        long kernel2 = this.gpu.createKernel(this.program, "simplex_sum_columns");
        try {
            this.gpu.setArgs(kernel2, this.perm, this.perm2d, this.gradients, inS, inX, inZ);
            this.gpu.setIntArg(kernel2, 6, scales.length);
            this.gpu.setIntArg(kernel2, 7, wx0);
            this.gpu.setIntArg(kernel2, 8, wz0);
            this.gpu.setIntArg(kernel2, 9, width);
            GpuDevice.check(CL10.clSetKernelArg1p(kernel2, 10, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(kernel2, 11, count);
            this.gpu.run(kernel2, count);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
        } finally {
            this.gpu.releaseKernel(kernel2);
            MemoryUtil.memFree(readBack);
            MemoryUtil.memFree(bs);
            MemoryUtil.memFree(bx);
            MemoryUtil.memFree(bz);
            this.gpu.release(inS);
            this.gpu.release(inX);
            this.gpu.release(inZ);
            this.gpu.release(out);
        }
        return result;
    }

    /** The same column sum on the CPU (one column), for parity and for the CPU side of the benchmark. */
    public static float cpuColumnSum(OpenSimplexNoise noise, float[] scales, float[] offX, float[] offZ, int wx, int wz) {
        float sum = 0.0f;
        for (int k = 0; k < scales.length; k++) {
            sum += noise.noise2(wx / scales[k] + offX[k], wz / scales[k] + offZ[k]) * (float) (k + 1);
        }
        return sum;
    }

    @Override
    public void close() {
        this.gpu.release(this.perm);
        this.gpu.release(this.perm2d);
        this.gpu.release(this.gradients);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
