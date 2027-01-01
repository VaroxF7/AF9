package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.CellNoise;
import com.ashfall.terrain.util.OpenSimplexNoise;
import com.ashfall.terrain.util.PerlinNoise;

/**
 * {@code TerraBiomeSource.computeBiome} for a block of columns on the GPU (see {@code biome_tree.cl}): the index into the host's biome palette of every
 * column, equal to the CPU's pick. The CPU supplies the blurred continent grid (landmass coordinates) and the {@link GpuBiomeTables}.
 */
public final class GpuBiomeTree implements AutoCloseable {

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long[] constant;
    private final long seed;
    private final long seedOffset;
    private final int continental;

    /**
     * @param defines {@code TerraGpuConfig.kernelDefines(continental)}
     * @param slotNames {@code TerraBiomeSource.GPU_SLOT_NAMES}
     */
    public GpuBiomeTree(GpuDevice gpu, String defines, OpenSimplexNoise terrain, PerlinNoise climate, CellNoise biomeCell, double[] climateParams,
            double[] ring, double[] cellParams, String[] slotNames, GpuBiomeTables tables) {
        this.gpu = gpu;
        StringBuilder slotDefines = new StringBuilder();
        for (int i = 0; i < slotNames.length; i++) slotDefines.append("#define NOV_SLOT_").append(slotNames[i]).append(' ').append(i).append('\n');
        String source = defines + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/simplex2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/terrain_parts.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/ocean.cl") + "\n"
                + GpuDevice.loadSource("/ashfall_terrain/gpu/mountains.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/noise2.cl") + "\n"
                + GpuDevice.loadSource("/ashfall_terrain/gpu/climate.cl") + "\n" + slotDefines + GpuDevice.loadSource("/ashfall_terrain/gpu/biome_pick.cl") + "\n"
                + GpuDevice.loadSource("/ashfall_terrain/gpu/biome_tree.cl");
        this.program = gpu.buildProgram(source);
        this.kernel = gpu.createKernel(this.program, "biome_block");
        this.constant = new long[] {
                gpu.readOnlyBuffer(GpuBuffers.ints(climate.gpuPermutation())), gpu.readOnlyBuffer(GpuBuffers.floats(climate.gpuGradients2())),
                gpu.readOnlyBuffer(GpuBuffers.ints(terrain.gpuPerm())), gpu.readOnlyBuffer(GpuBuffers.ints(terrain.gpuPerm2D())),
                gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D())),
                gpu.readOnlyBuffer(GpuBuffers.ints(tables.slots())), gpu.readOnlyBuffer(GpuBuffers.ints(tables.poolStart())),
                gpu.readOnlyBuffer(GpuBuffers.ints(tables.entIdx())), gpu.readOnlyBuffer(GpuBuffers.floats(tables.entT())),
                gpu.readOnlyBuffer(GpuBuffers.floats(tables.entR())), gpu.readOnlyBuffer(GpuBuffers.ints(tables.entFlags())),
                gpu.readOnlyBuffer(GpuBuffers.ints(tables.rareOk())), gpu.readOnlyBuffer(GpuBuffers.doubles(climateParams)),
                gpu.readOnlyBuffer(GpuBuffers.doubles(ring)), gpu.readOnlyBuffer(GpuBuffers.doubles(cellParams)) };
        this.seed = biomeCell.getSeed();
        this.seedOffset = biomeCell.getSeedOffset();
        this.continental = tables.continental() ? 1 : 0;
    }

    /**
     * Palette indices of the {@code width x height} columns whose first one (row-major) is (x0, z0). {@code grid} is the blurred continent field on the
     * 16-block grid in landmass coordinates (block + offset), row-major with {@code gridW} columns, first cell (gridX0, gridZ0), covering the block plus one cell. {@code riverChannels} is
     * {@code TerraRivers.channels} of the block.
     */
    public int[] biomes(int x0, int z0, int width, int height, float[] riverChannels, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        int n = width * height;
        int[] result = new int[n];
        if (n == 0) return result;
        ByteBuffer gridHost = GpuBuffers.floats(grid);
        ByteBuffer riverHost = GpuBuffers.floats(riverChannels);
        long gridDev = this.gpu.readOnlyBuffer(gridHost);
        long riverDev = this.gpu.readOnlyBuffer(riverHost);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            // 0 pp, 1 pg2, 2 perm, 3 perm2d, 4 grad2d, 5 grid, then the constant tables from slots on
            this.gpu.setArgs(this.kernel, this.constant[0], this.constant[1], this.constant[2], this.constant[3], this.constant[4], gridDev);
            this.gpu.setIntArg(this.kernel, 6, gridX0);
            this.gpu.setIntArg(this.kernel, 7, gridZ0);
            this.gpu.setIntArg(this.kernel, 8, gridW);
            for (int i = 5; i < this.constant.length; i++) {
                int arg = 9 + (i - 5);
                GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, arg, this.constant[i]), "clSetKernelArg1p(" + arg + ")");
            }
            int a = 9 + (this.constant.length - 5); // 19
            GpuDevice.check(CL10.clSetKernelArg1l(this.kernel, a, this.seed), "clSetKernelArg1l(seed)");
            GpuDevice.check(CL10.clSetKernelArg1l(this.kernel, a + 1, this.seedOffset), "clSetKernelArg1l(seedOffset)");
            this.gpu.setIntArg(this.kernel, a + 2, this.continental);
            this.gpu.setIntArg(this.kernel, a + 3, offX);
            this.gpu.setIntArg(this.kernel, a + 4, offZ);
            this.gpu.setIntArg(this.kernel, a + 5, x0);
            this.gpu.setIntArg(this.kernel, a + 6, z0);
            this.gpu.setIntArg(this.kernel, a + 7, width);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, a + 8, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, a + 9, n);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, a + 10, riverDev), "clSetKernelArg1p(riverChannels)");
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asIntBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            MemoryUtil.memFree(gridHost);
            MemoryUtil.memFree(riverHost);
            this.gpu.release(gridDev);
            this.gpu.release(riverDev);
            this.gpu.release(out);
        }
        return result;
    }

    @Override
    public void close() {
        for (long c : this.constant) this.gpu.release(c);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
