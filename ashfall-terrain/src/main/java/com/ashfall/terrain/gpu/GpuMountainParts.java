package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * Mountains, hill relief, Highland Savanna mask and the slope limiter on the GPU (see {@code mountains.cl}), for the parity test that proves each equals the CPU
 * before they join the height kernel. {@code defines} is {@code TerraGpuConfig.kernelDefines()}.
 */
public final class GpuMountainParts implements AutoCloseable {

    public static final int PARTS = 9;
    public static final String[] NAMES = { "mountainMask", "hillRelief", "highlandMask", "effectiveCoast", "mountains", "mountainElevation",
            "limitedMountainElevation", "emeraldWeight", "rubyWeight" };

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long perm2d;
    private final long gradients;

    public GpuMountainParts(GpuDevice gpu, OpenSimplexNoise noise, String defines) {
        this.gpu = gpu;
        String source = defines + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/simplex2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/terrain_parts.cl")
                + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/mountains.cl");
        this.program = gpu.buildProgram(source);
        this.kernel = gpu.createKernel(this.program, "mountain_parts");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm()));
        this.perm2d = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm2D()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D()));
    }

    /**
     * {@code PARTS} floats per column. {@code grid} is the blurred continent field on the 16-block grid, row-major with {@code gridW} columns, whose
     * first cell is (gridX0, gridZ0); (offX, offZ) is the landmass offset.
     */
    public float[] parts(int[] wxs, int[] wzs, float[] flats, float[] temps, float[] rains, float[] grid, int gridX0, int gridZ0, int gridW, int offX, int offZ) {
        int n = wxs.length;
        float[] result = new float[n * PARTS];
        if (n == 0) return result;
        ByteBuffer[] host = { GpuBuffers.ints(wxs), GpuBuffers.ints(wzs), GpuBuffers.floats(flats), GpuBuffers.floats(temps), GpuBuffers.floats(rains),
                GpuBuffers.floats(grid) };
        long[] dev = new long[host.length];
        for (int i = 0; i < host.length; i++) dev[i] = this.gpu.readOnlyBuffer(host[i]);
        long out = this.gpu.writeOnlyBuffer(4L * n * PARTS);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n * PARTS).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.perm2d, this.gradients, dev[0], dev[1], dev[2], dev[3], dev[4], dev[5]);
            this.gpu.setIntArg(this.kernel, 9, gridX0);
            this.gpu.setIntArg(this.kernel, 10, gridZ0);
            this.gpu.setIntArg(this.kernel, 11, gridW);
            this.gpu.setIntArg(this.kernel, 12, offX);
            this.gpu.setIntArg(this.kernel, 13, offZ);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 14, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 15, n);
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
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
