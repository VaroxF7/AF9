package com.ashfall.terrain.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.lwjgl.system.MemoryUtil;

/** Native staging buffers for kernel arguments. The caller frees them with {@link MemoryUtil#memFree}. */
final class GpuBuffers {

    private GpuBuffers() {}

    static ByteBuffer floats(float[] data) {
        ByteBuffer buf = MemoryUtil.memAlloc(Math.max(4, data.length * 4)).order(ByteOrder.nativeOrder());
        buf.asFloatBuffer().put(data);
        return buf;
    }

    static ByteBuffer ints(int[] data) {
        ByteBuffer buf = MemoryUtil.memAlloc(Math.max(4, data.length * 4)).order(ByteOrder.nativeOrder());
        buf.asIntBuffer().put(data);
        return buf;
    }

    static ByteBuffer doubles(double[] data) {
        ByteBuffer buf = MemoryUtil.memAlloc(Math.max(8, data.length * 8)).order(ByteOrder.nativeOrder());
        buf.asDoubleBuffer().put(data);
        return buf;
    }
}
