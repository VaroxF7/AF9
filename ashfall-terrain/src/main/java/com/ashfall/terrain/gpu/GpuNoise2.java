package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.PerlinNoise;

/**
 * {@link PerlinNoise#noise2(float, float)} for many points at once on the GPU, with the very same tables as the CPU noise and the same bits as its
 * answer. Phase 1 only (see docs/ashfall_terrain-gpu.md): terrain height uses OpenSimplexNoise (double), not this Perlin noise, which serves climate and continent warping, so nothing calls this yet. A point at a time would be slower than the CPU, so only batches belong here.
 */
public final class GpuNoise2 implements AutoCloseable {

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long permutation;
    private final long gradients;

    public GpuNoise2(GpuDevice gpu, PerlinNoise noise) {
        this.gpu = gpu;
        this.program = gpu.buildProgram(GpuDevice.loadSource("/ashfall_terrain/gpu/noise2.cl"));
        this.kernel = gpu.createKernel(this.program, "noise2_batch");
        this.permutation = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPermutation()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.floats(noise.gpuGradients2()));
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
            this.gpu.setArgs(this.kernel, this.permutation, this.gradients, inX, inY, out);
            this.gpu.setIntArg(this.kernel, 5, n);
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
        this.gpu.release(this.permutation);
        this.gpu.release(this.gradients);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
