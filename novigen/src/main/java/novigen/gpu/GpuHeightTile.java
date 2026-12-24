package novigen.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import novigen.util.OpenSimplexNoise;

/**
 * {@code NovigenTerrain.computeHeight} for a whole tile of columns on the GPU (see {@code height.cl}). The CPU supplies, per column, what the biome layer
 * and the continent point field decide (flatness, lowland, flooded, temp, rain, the raw continent value) and, once per tile, the blurred continent
 * grid; the kernel does all the noise. {@code defines} is {@code NovigenGpuConfig.kernelDefines(continental)}.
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
        String source = defines + "\n" + GpuDevice.loadSource("/novigen/gpu/simplex2.cl") + "\n" + GpuDevice.loadSource("/novigen/gpu/terrain_parts.cl")
                + "\n" + GpuDevice.loadSource("/novigen/gpu/ocean.cl") + "\n" + GpuDevice.loadSource("/novigen/gpu/mountains.cl") + "\n" + GpuDevice.loadSource("/novigen/gpu/height.cl");
        this.program = gpu.buildProgram(source);
        this.kernel = gpu.createKernel(this.program, "height_tile");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm()));
        this.perm2d = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm2D()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D()));
    }

    /**
     * Heights of the {@code width x (flats.length / width)} tile whose first column (row-major) is (tileX0, tileZ0). {@code grid} is the blurred
     * continent field on the 16-block grid, row-major with {@code gridW} columns, first cell (gridX0, gridZ0), covering the tile plus 64 blocks each side.
     */
    public int[] heights(int tileX0, int tileZ0, int width, int seaLevel, float[] flats, float[] lowlands, float[] floods, float[] temps, float[] rains,
            float[] raws, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        return heights(tileX0, tileZ0, width, seaLevel, flats, lowlands, floods, new float[flats.length], temps, rains, raws, grid, gridX0, gridZ0, gridW, offX, offZ);
    }

    /** As above with {@code terraced}: per column 0..1 how much Sand Swept Savanna terracing the biome layer asks for. */
    public int[] heights(int tileX0, int tileZ0, int width, int seaLevel, float[] flats, float[] lowlands, float[] floods, float[] terraced, float[] temps, float[] rains,
            float[] raws, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        return heights(tileX0, tileZ0, width, seaLevel, flats, lowlands, floods, terraced, new float[flats.length], temps, rains, raws, grid, gridX0, gridZ0, gridW, offX, offZ);
    }

    /** As above with {@code dunes}: per column 0..1 how much desert dune terrain the biome layer asks for. */
    public int[] heights(int tileX0, int tileZ0, int width, int seaLevel, float[] flats, float[] lowlands, float[] floods, float[] terraced, float[] dunes, float[] temps, float[] rains,
            float[] raws, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        int n = flats.length;
        int[] result = new int[n];
        if (n == 0) return result;
        ByteBuffer[] host = { GpuBuffers.floats(flats), GpuBuffers.floats(lowlands), GpuBuffers.floats(floods), GpuBuffers.floats(temps),
                GpuBuffers.floats(rains), GpuBuffers.floats(raws), GpuBuffers.floats(grid), GpuBuffers.floats(terraced), GpuBuffers.floats(dunes) };
        long[] dev = new long[host.length];
        for (int i = 0; i < host.length; i++) dev[i] = this.gpu.readOnlyBuffer(host[i]);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.perm2d, this.gradients, dev[0], dev[1], dev[2], dev[3], dev[4], dev[5], dev[6]);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 21, dev[7]), "clSetKernelArg1p(terraced)");
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 22, dev[8]), "clSetKernelArg1p(dunes)");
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
