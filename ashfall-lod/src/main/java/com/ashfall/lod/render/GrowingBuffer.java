package com.ashfall.lod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Supplier;

/**
 * A GPU buffer with a CPU staging area next to it. Fill {@link #staging}, then {@link #upload}.
 */
final class GrowingBuffer implements AutoCloseable {

    private final Supplier<String> label;
    private final int usage;
    private GpuBuffer gpu;
    private ByteBuffer cpu;

    GrowingBuffer(String label, int usage, int initialBytes) {
        this.label = () -> label;
        this.usage = usage | GpuBuffer.USAGE_COPY_DST;
        this.gpu = RenderSystem.getDevice().createBuffer(this.label, this.usage, initialBytes);
    }

    /** @return an empty little-endian area of at least this size; its old content is lost */
    ByteBuffer staging(int bytes) {
        if (cpu == null || cpu.capacity() < bytes) {
            if (cpu != null) {
                MemoryUtil.memFree(cpu);
            }
            cpu = MemoryUtil.memAlloc(Math.max(4096, bytes + bytes / 2));
        }
        cpu.clear().order(ByteOrder.nativeOrder());
        return cpu;
    }

    /** Sends everything written to the staging area to the start of the GPU buffer. */
    void upload() {
        cpu.flip();
        if (!cpu.hasRemaining()) {
            return;
        }
        if (gpu.size() < cpu.remaining()) {
            gpu.close();
            gpu = RenderSystem.getDevice().createBuffer(label, usage, cpu.remaining() + cpu.remaining() / 2 + 3 & ~3);
        }
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(gpu.slice(0, cpu.remaining()), cpu);
    }

    /** Sends a part of {@code data}, or all of it if the buffer was too small so far. */
    void upload(int[] data, int from, int to) {
        if (gpu.size() < data.length * 4L) {
            from = 0;
            to = data.length;
        }
        if (from >= to) {
            return;
        }
        ByteBuffer out = staging((to - from) * 4);
        out.asIntBuffer().put(data, from, to - from);
        out.position((to - from) * 4);
        if (to - from == data.length) {
            upload();
            return;
        }
        out.flip();
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(gpu.slice(from * 4L, out.remaining()), out);
    }

    GpuBuffer gpu() {
        return gpu;
    }

    @Override
    public void close() {
        gpu.close();
        if (cpu != null) {
            MemoryUtil.memFree(cpu);
            cpu = null;
        }
    }
}
