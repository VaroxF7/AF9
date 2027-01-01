package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * {@code TerraTerrain.computeHeight} for a whole tile of columns on the GPU (see {@code height.cl}). The CPU supplies, per column, what the biome layer
 * and the continent point field decide (flatness, lowland, flooded, temp, rain, the raw continent value) and, once per tile, the blurred continent
 * grid; the kernel does all the noise. {@code defines} is {@code TerraGpuConfig.kernelDefines(continental)}.
 */
public final class GpuHeightTile implements AutoCloseable {

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long perm2d;
    private final long gradients;

    public GpuHeightTile(GpuDevice gpu, OpenSimplexNoise noise, String defines) {
        this.gpu = gpu;
        String source = defines + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/simplex2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/terrain_parts.cl")
                + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/ocean.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/mountains.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/height.cl");
        this.program = gpu.buildProgram(source);
        this.kernel = gpu.createKernel(this.program, "height_tile");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm()));
        this.perm2d = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm2D()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D()));
    }

    /**
     * Heights of the {@code width x (flats.length / width)} tile whose first column (row-major) is (tileX0, tileZ0). {@code terraced} and {@code dunes}: per column 0..1 how much
     * Sand Swept Savanna terracing and desert dune terrain the biome layer asks for. {@code rivers}: the river at every column ({@code TerraRivers.columns}). {@code grid} is
     * the blurred continent field on the 16-block grid, row-major with {@code gridW} columns, first cell (gridX0, gridZ0), covering the tile plus 64 blocks each side.
     */
    public int[] heights(int tileX0, int tileZ0, int width, int seaLevel, float[] flats, float[] lowlands, float[] floods, float[] terraced, float[] dunes, float[] temps, float[] rains,
            float[] raws, float[] rivers, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        int n = flats.length;
        int[] result = new int[n];
        if (n == 0) return result;
        ByteBuffer[] host = { GpuBuffers.floats(flats), GpuBuffers.floats(lowlands), GpuBuffers.floats(floods), GpuBuffers.floats(temps),
                GpuBuffers.floats(rains), GpuBuffers.floats(raws), GpuBuffers.floats(grid), GpuBuffers.floats(terraced), GpuBuffers.floats(dunes), GpuBuffers.floats(rivers) };
        long[] dev = new long[host.length];
        for (int i = 0; i < host.length; i++) dev[i] = this.gpu.readOnlyBuffer(host[i]);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.perm2d, this.gradients, dev[0], dev[1], dev[2], dev[3], dev[4], dev[5], dev[6]);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 21, dev[7]), "clSetKernelArg1p(terraced)");
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 22, dev[8]), "clSetKernelArg1p(dunes)");
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 23, dev[9]), "clSetKernelArg1p(rivers)");
            int[] ints = { gridX0, gridZ0, gridW, offX, offZ, tileX0, tileZ0, width, seaLevel };
            for (int i = 0; i < ints.length; i++) this.gpu.setIntArg(this.kernel, 10 + i, ints[i]);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 19, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 20, n);
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asIntBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            for (ByteBuffer b : host) MemoryUtil.memFree(b);
            for (long d : dev) this.gpu.release(d);
            this.gpu.release(out);
        }
        return result;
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
