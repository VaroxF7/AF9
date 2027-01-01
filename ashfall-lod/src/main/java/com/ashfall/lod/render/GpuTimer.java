package com.ashfall.lod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPass;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Measures how long the graphics card works on the LOD. Only runs for a few frames when asked, because some drivers draw
 * much slower while they are being watched.
 */
final class GpuTimer implements AutoCloseable {

    static final int PREPARE = 0;
    static final int PREPARED = 1;
    static final int SOLID = 2;
    static final int LOOK_AGAIN = 3;
    static final int LOOKED_AGAIN = 4;
    static final int SOLID_DONE = 5;
    static final int WATER = 6;
    static final int WATER_DONE = 7;
    private static final int POINTS = 8;

    static final int FRAMES = 60;
    /** After this many frames the graphics card is done with the last one that was measured. */
    private static final int WAIT = 10;
    /** The start of {@link GpuCulling}'s draws, once for each of its two parts. */
    static final int COUNT_BYTES = 32;
    private static final int QUADS_OFFSET = 16;

    private final int frames;
    private final GpuQueryPool times;
    private final @Nullable GpuBuffer counts;
    private final String how;
    private final Consumer<String> done;
    private int frame = -1;

    /**
     * @param culled whether {@link GpuCulling} is used
     * @param how    what is measured
     */
    GpuTimer(int frames, boolean culled, String how, Consumer<String> done) {
        this.how = how;
        this.frames = frames;
        this.times = RenderSystem.getDevice().createTimestampQueryPool(frames * POINTS);
        this.done = done;
        this.counts = culled ? RenderSystem.getDevice().createBuffer(() -> "Ashfall LOD counts", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, COUNT_BYTES * 2) : null;
    }

    /** @return whether it is finished and has told the result */
    boolean nextFrame() {
        frame++;
        if (frame < frames + WAIT) {
            return false;
        }
        done.accept(result());
        return true;
    }

    /** @return where to copy the numbers of this frame to, {@code null} if they are not wanted */
    @Nullable GpuBuffer counts() {
        return frame == frames - 1 ? counts : null;
    }

    void mark(int point) {
        if (frame < frames) {
            RenderSystem.getDevice().createCommandEncoder().writeTimestamp(times, frame * POINTS + point);
        }
    }

    void mark(RenderPass pass, int point) {
        if (frame < frames) {
            pass.writeTimestamp(times, frame * POINTS + point);
        }
    }

    private String result() {
        double unit = RenderSystem.getDevice().getDeviceInfo().timestampPeriod() / 1e6;
        OptionalLong[] values = times.getValues(0, frames * POINTS);
        double choosing = 0;
        double solid = 0;
        double water = 0;
        for (int i = 0; i < frames; i++) {
            choosing += between(values, i, PREPARE, PREPARED) + between(values, i, LOOK_AGAIN, LOOKED_AGAIN);
            solid += between(values, i, SOLID, LOOK_AGAIN) + between(values, i, LOOKED_AGAIN, SOLID_DONE);
            water += between(values, i, WATER, WATER_DONE);
        }
        unit /= frames;
        String text = String.format(Locale.ROOT, "graphics card %.2f ms per frame %s (choosing %.2f, solid %.2f, water %.2f)",
                (choosing + solid + water) * unit, how, choosing * unit, solid * unit, water * unit);
        if (counts != null) {
            try (var view = counts.slice().map(true, false)) {
                int first = view.data().getInt(QUADS_OFFSET);
                int second = view.data().getInt(COUNT_BYTES + QUADS_OFFSET);
                text += String.format(Locale.ROOT, ", %.3fM faces drawn (%.3fM at once, %.3fM after a second look)", (first + second) / 1e6, first / 1e6, second / 1e6);
            }
        }
        return text;
    }

    private static double between(OptionalLong[] values, int frame, int from, int to) {
        OptionalLong start = values[frame * POINTS + from];
        OptionalLong end = values[frame * POINTS + to];
        return start.isPresent() && end.isPresent() ? end.getAsLong() - start.getAsLong() : 0;
    }

    @Override
    public void close() {
        times.close();
        if (counts != null) {
            counts.close();
        }
    }
}
