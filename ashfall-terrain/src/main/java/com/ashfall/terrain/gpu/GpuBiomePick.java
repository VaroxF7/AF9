package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.CellNoise;
import com.ashfall.terrain.util.PerlinNoise;

/**
 * The climate and the noise inputs of the biome pick for a block of columns on the GPU (see {@code biome_pick.cl}): per column
 * {temperature, rain, warped x, warped z, detail, subDetail, flavT, flavR, tPick}, equal to {@code TerraBiomeSource.climateAt} and
 * {@code TerraBiomeSource.pickInputs} in every bit.
 */
public final class GpuBiomePick implements AutoCloseable {

    /** values per column in {@link #inputs} */
    public static final int STRIDE = 9;

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long gradients;
    private final long climateParams;
    private final long ring;
    private final long cellParams;
    private final long seed;
    private final long seedOffset;

    /**
     * @param climateParams {@code TerraBiomeSource.gpuClimateParams()}
     * @param ring the (cos, sin) pairs of the rounding ring, {@code TerraBiomeSource.gpuCellRing()}
     * @param cellParams jitter, size factor, rounding radius, scale ({@code TerraBiomeSource.gpuCellParams()})
     */
    public GpuBiomePick(GpuDevice gpu, PerlinNoise climateNoise, CellNoise biomeCell, double[] climateParams, double[] ring, double[] cellParams) {
        this.gpu = gpu;
        this.program = gpu.buildProgram(GpuDevice.loadSource("/ashfall_terrain/gpu/noise2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/climate.cl") + "\n"
                + GpuDevice.loadSource("/ashfall_terrain/gpu/biome_pick.cl"));
        this.kernel = gpu.createKernel(this.program, "pick_inputs_block");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(climateNoise.gpuPermutation()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.floats(climateNoise.gpuGradients2()));
        this.climateParams = gpu.readOnlyBuffer(GpuBuffers.doubles(climateParams));
        this.ring = gpu.readOnlyBuffer(GpuBuffers.doubles(ring));
        this.cellParams = gpu.readOnlyBuffer(GpuBuffers.doubles(cellParams));
        this.seed = biomeCell.getSeed();
        this.seedOffset = biomeCell.getSeedOffset();
    }

    /** {@code out[(row * width + col) * STRIDE + k]} for the columns {@code (x0 + col, z0 + row)}. */
    public double[] inputs(int x0, int z0, int width, int height) {
        int n = width * height;
        double[] result = new double[n * STRIDE];
        if (n == 0) return result;
        long out = this.gpu.writeOnlyBuffer(8L * STRIDE * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(8 * STRIDE * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.gradients, this.climateParams, this.ring, this.cellParams);
            GpuDevice.check(CL10.clSetKernelArg1l(this.kernel, 5, this.seed), "clSetKernelArg1l(seed)");
            GpuDevice.check(CL10.clSetKernelArg1l(this.kernel, 6, this.seedOffset), "clSetKernelArg1l(seedOffset)");
            this.gpu.setIntArg(this.kernel, 7, x0);
            this.gpu.setIntArg(this.kernel, 8, z0);
            this.gpu.setIntArg(this.kernel, 9, width);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 10, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 11, n);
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
        this.gpu.release(this.climateParams);
        this.gpu.release(this.ring);
        this.gpu.release(this.cellParams);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
