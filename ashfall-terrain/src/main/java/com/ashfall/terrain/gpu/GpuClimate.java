package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.PerlinNoise;

/**
 * {@code TerraBiomeSource.climateAt} for a block of columns on the GPU (see {@code climate.cl}): {temperature, rain, warped x, warped z} per column,
 * equal to the CPU's in every bit. {@code params} is {@code TerraBiomeSource.gpuClimateParams()}.
 */
public final class GpuClimate implements AutoCloseable {

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long gradients;
    private final long params;

    public GpuClimate(GpuDevice gpu, PerlinNoise climateNoise, double[] params) {
        this.gpu = gpu;
        this.program = gpu.buildProgram(GpuDevice.loadSource("/ashfall_terrain/gpu/noise2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/climate.cl"));
        this.kernel = gpu.createKernel(this.program, "climate_block");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(climateNoise.gpuPermutation()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.floats(climateNoise.gpuGradients2()));
        this.params = gpu.readOnlyBuffer(GpuBuffers.doubles(params));
    }

    /** {@code out[(row * width + col) * 4 + k]} = {@code climateAt(x0 + col, z0 + row)[k]} for a {@code width x height} block. */
    public double[] climate(int x0, int z0, int width, int height) {
        int n = width * height;
        double[] result = new double[n * 4];
        if (n == 0) return result;
        long out = this.gpu.writeOnlyBuffer(32L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(32 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.gradients, this.params);
            this.gpu.setIntArg(this.kernel, 3, x0);
            this.gpu.setIntArg(this.kernel, 4, z0);
            this.gpu.setIntArg(this.kernel, 5, width);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 6, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 7, n);
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asDoubleBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            this.gpu.release(out);
        }
        return result;
    }

    @Override
    public void close() {
        this.gpu.release(this.perm);
        this.gpu.release(this.gradients);
        this.gpu.release(this.params);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
