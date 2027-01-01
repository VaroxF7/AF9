package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.OpenSimplexNoise;

/**
 * The noise-only building blocks of {@code TerraTerrain.computeHeight} (rivers, Highland Savanna, islands, coast, shore) on the GPU, for the parity test that
 * proves each one equals the CPU before they are assembled into the height kernel. See {@code terrain_parts.cl} for the list and the order of the
 * {@link #PARTS} values per column.
 */
public final class GpuTerrainParts implements AutoCloseable {

    public static final int PARTS = 21;
    public static final String[] NAMES = { "highlandHeight", "closedGround", "carveMouth", "riverMaxDepth", "coastRagged", "coastNotch",
            "effectiveCoast", "beachWidth", "stonyShore", "carveValley", "carveChannel", "bedDepth", "riverPool", "smin", "round", "warpX",
            "rockyRidgeStrength", "rockyRidgeWidth", "rockyRidgeRelief", "rockyShore", "cliffMix" };

    private final GpuDevice gpu;
    private final long program;
    private final long kernel;
    private final long perm;
    private final long perm2d;
    private final long gradients;

    /** @param defines {@code TerraGpuConfig.kernelDefines()} (the archipelago settings select the coast code) */
    public GpuTerrainParts(GpuDevice gpu, OpenSimplexNoise noise, String defines) {
        this.gpu = gpu;
        this.program = gpu.buildProgram(defines + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/simplex2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/terrain_parts.cl"));
        this.kernel = gpu.createKernel(this.program, "terrain_parts");
        this.perm = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm()));
        this.perm2d = gpu.readOnlyBuffer(GpuBuffers.ints(noise.gpuPerm2D()));
        this.gradients = gpu.readOnlyBuffer(GpuBuffers.doubles(OpenSimplexNoise.gpuGradients2D()));
    }

    /** {@code PARTS} floats per column, column-major by index. {@code rivers}: bank, half width, bend and tunnel per column. */
    public float[] parts(int[] wxs, int[] wzs, float[] coasts, float[] lands, float[] rivers, int seaLevel) {
        int n = wxs.length;
        float[] result = new float[n * PARTS];
        if (n == 0) return result;
        ByteBuffer bx = GpuBuffers.ints(wxs);
        ByteBuffer bz = GpuBuffers.ints(wzs);
        ByteBuffer bc = GpuBuffers.floats(coasts);
        ByteBuffer bl = GpuBuffers.floats(lands);
        ByteBuffer br = GpuBuffers.floats(rivers);
        long inX = this.gpu.readOnlyBuffer(bx);
        long inZ = this.gpu.readOnlyBuffer(bz);
        long inC = this.gpu.readOnlyBuffer(bc);
        long inL = this.gpu.readOnlyBuffer(bl);
        long inR = this.gpu.readOnlyBuffer(br);
        long out = this.gpu.writeOnlyBuffer(4L * n * PARTS);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n * PARTS).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.perm, this.perm2d, this.gradients, inX, inZ, inC, inL);
            this.gpu.setIntArg(this.kernel, 7, seaLevel);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 8, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 9, n);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 10, inR), "clSetKernelArg1p(rivers)");
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            MemoryUtil.memFree(bx);
            MemoryUtil.memFree(bz);
            MemoryUtil.memFree(bc);
            MemoryUtil.memFree(bl);
            MemoryUtil.memFree(br);
            this.gpu.release(inX);
            this.gpu.release(inZ);
            this.gpu.release(inC);
            this.gpu.release(inL);
            this.gpu.release(inR);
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
