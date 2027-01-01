package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.opencl.CL10;
import org.lwjgl.system.MemoryUtil;

import com.ashfall.terrain.util.ContinentalNoise;

/**
 * {@link ContinentalNoise#getValue} for a block of columns on the GPU (see {@code continent.cl}). The CPU computes the point tables the block can see
 * (a handful of query cells); the kernel does the per-column work: warp, nearest-field search, continent separation, islands. The answer equals the
 * CPU's in every bit, or the call throws and the caller uses the CPU for that block.
 */
public final class GpuContinent implements AutoCloseable {

    private final GpuDevice gpu;
    private final ContinentalNoise continents;
    private final long program;
    private final long kernel;
    private final long px, gx, py, gy, params;

    public GpuContinent(GpuDevice gpu, ContinentalNoise continents) {
        this.gpu = gpu;
        this.continents = continents;
        this.program = gpu.buildProgram(GpuDevice.loadSource("/ashfall_terrain/gpu/noise2.cl") + "\n" + GpuDevice.loadSource("/ashfall_terrain/gpu/continent.cl"));
        this.kernel = gpu.createKernel(this.program, "continent_value");
        this.px = gpu.readOnlyBuffer(GpuBuffers.ints(continents.gpuWarpX().gpuPermutation()));
        this.gx = gpu.readOnlyBuffer(GpuBuffers.floats(continents.gpuWarpX().gpuGradients2()));
        this.py = gpu.readOnlyBuffer(GpuBuffers.ints(continents.gpuWarpY().gpuPermutation()));
        this.gy = gpu.readOnlyBuffer(GpuBuffers.floats(continents.gpuWarpY().gpuGradients2()));
        this.params = gpu.readOnlyBuffer(GpuBuffers.doubles(continents.gpuParams()));
    }

    /**
     * {@code out[row * width + col] = continents.getValue(x0 + col, z0 + row)} for a {@code width x height} block.
     *
     * @throws IllegalStateException when some column could not be answered exactly (the caller then asks the CPU)
     */
    public float[] values(int x0, int z0, int width, int height) {
        int n = width * height;
        float[] result = new float[n];
        if (n == 0) return result;
        double[] p = this.continents.gpuParams();
        double reach = this.continents.gpuWarpReach(), cell = p[4], offX = p[2], offZ = p[3];
        int cx0 = (int) Math.floor((x0 - reach + offX) / cell), cx1 = (int) Math.floor((x0 + width + reach + offX) / cell);
        int cz0 = (int) Math.floor((z0 - reach + offZ) / cell), cz1 = (int) Math.floor((z0 + height + reach + offZ) / cell);
        ContinentalNoise.GpuTables t = this.continents.gpuTables(cx0, cz0, cx1, cz1);
        ByteBuffer[] host = { GpuBuffers.ints(t.continentOffsets), GpuBuffers.doubles(t.continents), GpuBuffers.ints(t.islandOffsets), GpuBuffers.doubles(t.islands) };
        long[] dev = new long[host.length];
        for (int i = 0; i < host.length; i++) dev[i] = this.gpu.readOnlyBuffer(host[i]);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(this.kernel, this.px, this.gx, this.py, this.gy, dev[0], dev[1], dev[2], dev[3], this.params);
            int[] ints = { x0, z0, width, t.cellX0, t.cellZ0, t.nx, t.nz };
            for (int i = 0; i < ints.length; i++) this.gpu.setIntArg(this.kernel, 9 + i, ints[i]);
            GpuDevice.check(CL10.clSetKernelArg1p(this.kernel, 16, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(this.kernel, 17, n);
            this.gpu.run(this.kernel, n);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            for (ByteBuffer b : host) MemoryUtil.memFree(b);
            for (long d : dev) this.gpu.release(d);
            this.gpu.release(out);
        }
        for (float v : result) {
            if (v != v) throw new IllegalStateException("the GPU continent kernel could not answer a column exactly");
        }
        return result;
    }

    /**
     * {@code TerraTerrain.gridContinent} (the blurred continent value on the 16-block grid) for a {@code gridW x gridH} block of grid points whose first is
     * (gridX0, gridZ0): row-major, as the height kernel's {@code grid} argument wants it. Throws like {@link #values} when a point cannot be answered exactly.
     */
    public float[] grid(int gridX0, int gridZ0, int gridW, int gridH) {
        int n = gridW * gridH;
        float[] result = new float[n];
        if (n == 0) return result;
        double[] p = this.continents.gpuParams();
        double reach = this.continents.gpuWarpReach() + 48.0, cell = p[4], offX = p[2], offZ = p[3];
        int cx0 = (int) Math.floor((gridX0 * 16.0 - reach + offX) / cell), cx1 = (int) Math.floor(((gridX0 + gridW) * 16.0 + reach + offX) / cell);
        int cz0 = (int) Math.floor((gridZ0 * 16.0 - reach + offZ) / cell), cz1 = (int) Math.floor(((gridZ0 + gridH) * 16.0 + reach + offZ) / cell);
        ContinentalNoise.GpuTables t = this.continents.gpuTables(cx0, cz0, cx1, cz1);
        long gk = this.gpu.createKernel(this.program, "continent_grid");
        ByteBuffer[] host = { GpuBuffers.ints(t.continentOffsets), GpuBuffers.doubles(t.continents), GpuBuffers.ints(t.islandOffsets), GpuBuffers.doubles(t.islands) };
        long[] dev = new long[host.length];
        for (int i = 0; i < host.length; i++) dev[i] = this.gpu.readOnlyBuffer(host[i]);
        long out = this.gpu.writeOnlyBuffer(4L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(gk, this.px, this.gx, this.py, this.gy, dev[0], dev[1], dev[2], dev[3], this.params);
            int[] ints = { gridX0, gridZ0, gridW, t.cellX0, t.cellZ0, t.nx, t.nz };
            for (int i = 0; i < ints.length; i++) this.gpu.setIntArg(gk, 9 + i, ints[i]);
            GpuDevice.check(CL10.clSetKernelArg1p(gk, 16, out), "clSetKernelArg1p(out)");
            this.gpu.setIntArg(gk, 17, n);
            this.gpu.run(gk, n);
            this.gpu.read(out, readBack);
            readBack.asFloatBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            for (ByteBuffer b : host) MemoryUtil.memFree(b);
            for (long d : dev) this.gpu.release(d);
            this.gpu.release(out);
            this.gpu.releaseKernel(gk);
        }
        for (float v : result) {
            if (v != v) throw new IllegalStateException("the GPU continent grid kernel could not answer a point exactly");
        }
        return result;
    }

    /** {@code Math.hypot(xs[i], ys[i])} on the device (NaN where the port does not cover the operands); parity-test support. */
    public double[] hypot(double[] xs, double[] ys) {
        int n = xs.length;
        double[] result = new double[n];
        long hk = this.gpu.createKernel(this.program, "hypot_batch");
        ByteBuffer bx = GpuBuffers.doubles(xs), by = GpuBuffers.doubles(ys);
        long inX = this.gpu.readOnlyBuffer(bx), inY = this.gpu.readOnlyBuffer(by), out = this.gpu.writeOnlyBuffer(8L * n);
        ByteBuffer readBack = MemoryUtil.memAlloc(8 * n).order(ByteOrder.nativeOrder());
        try {
            this.gpu.setArgs(hk, inX, inY, out);
            this.gpu.setIntArg(hk, 3, n);
            this.gpu.run(hk, n);
            this.gpu.read(out, readBack);
            readBack.asDoubleBuffer().get(result);
        } finally {
            MemoryUtil.memFree(readBack);
            MemoryUtil.memFree(bx);
            MemoryUtil.memFree(by);
            this.gpu.release(inX);
            this.gpu.release(inY);
            this.gpu.release(out);
            this.gpu.releaseKernel(hk);
        }
        return result;
    }

    @Override
    public void close() {
        for (long b : new long[] { this.px, this.gx, this.py, this.gy, this.params }) this.gpu.release(b);
        this.gpu.releaseKernel(this.kernel);
        CL10.clReleaseProgram(this.program);
    }
}
