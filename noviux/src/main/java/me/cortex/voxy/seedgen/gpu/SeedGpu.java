package me.cortex.voxy.seedgen.gpu;

import java.util.Random;

import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;

/**
 * Foundation of the GPU path for SeedGen: finds out once whether this machine has an OpenCL GPU whose arithmetic
 * reproduces Novigen's terrain noise bit for bit, and says why not when it does not.
 *
 * <p>Nothing here changes the terrain. A fill only ever uses the GPU when {@link #ready()} is true, and every caller keeps the CPU
 * path as the answer for "not ready", so a machine without a driver, without the binding, with a GPU that rounds differently or with one
 * that would only hold the processor up simply stays on the CPU and produces the identical world.
 *
 * <p>The OpenCL binding (lwjgl-opencl) is shipped inside the Noviux jar. Novigen owns the kernels and the device wrapper
 * ({@code novigen.gpu}); this class only runs them. Everything that touches the binding or Novigen's GPU classes is in {@link Probe},
 * so a missing class fails inside {@link #probe()} (caught) instead of when this class loads.
 */
public final class SeedGpu {
    public enum State { UNTESTED, READY, UNAVAILABLE }

    /** The result of the startup self-test. {@code detail} is the device name when ready, otherwise the reason. */
    public record Status(State state, String device, String detail, int samples, long selfTestMillis) {
        public String describe() {
            return switch (this.state) {
                case READY -> "GPU ready: " + this.detail + " (self-test: " + this.samples + " noise values equal to Java in every bit, " + this.selfTestMillis + " ms)";
                case UNAVAILABLE -> "GPU not used, the CPU builds the terrain: " + this.detail;
                case UNTESTED -> "GPU not tested yet";
            };
        }
    }

    /** Points sampled by the self-test: enough to cover every simplex cell type and the float ranges the terrain uses. */
    static final int SELF_TEST_SAMPLES = 1 << 16;

    private static volatile Status status = new Status(State.UNTESTED, "", "", 0, 0);
    private static final Object LOCK = new Object();

    private SeedGpu() {}

    /** True when the GPU passed the self-test. Runs the self-test on first call (a few hundred ms), then answers from the cache. */
    public static boolean ready() {
        return status().state() == State.READY;
    }

    /** The cached self-test result, running it on first call. */
    public static Status status() {
        Status s = status;
        if (s.state() != State.UNTESTED) return s;
        synchronized (LOCK) {
            if (status.state() == State.UNTESTED) {
                status = probe();
                VoxySeedGen.LOGGER.info("Noviux SeedGen: {}", status.describe());
            }
            return status;
        }
    }

    /** the self-test's result without running it */
    public static String lastKnown() {
        return status.describe();
    }

    /** Forgets the result so the next call tests again (the /voxy seedgen gpu retest command, and tests). */
    public static void reset() {
        synchronized (LOCK) {
            status = new Status(State.UNTESTED, "", "", 0, 0);
        }
    }

    /** Runs the self-test now. Never throws: any failure is an {@link State#UNAVAILABLE} result with the reason. */
    static Status probe() {
        long t0 = System.nanoTime();
        try {
            return Probe.run(t0);
        } catch (Throwable t) {
            // NoClassDefFoundError (no binding / no Novigen), UnsatisfiedLinkError (no OpenCL library), or any OpenCL error
            return new Status(State.UNAVAILABLE, "", reason(t), 0, (System.nanoTime() - t0) / 1_000_000L);
        }
    }

    static String reason(Throwable t) {
        if (t instanceof NoClassDefFoundError || t instanceof ClassNotFoundException) return "the OpenCL binding or Novigen's GPU code is not loaded (" + t.getMessage() + ")";
        if (t instanceof UnsatisfiedLinkError) return "no OpenCL driver found (" + t.getMessage() + ")";
        return t.toString();
    }

    /** The only class that touches the OpenCL binding and Novigen's GPU classes. */
    private static final class Probe {
        static Status run(long t0) {
            try (novigen.gpu.GpuDevice device = novigen.gpu.GpuDevice.open()) {
                if (device == null) return new Status(State.UNAVAILABLE, "", "no usable OpenCL GPU (no driver, no device, or the binding is missing)", 0, (System.nanoTime() - t0) / 1_000_000L);
                int bad = selfTest(device);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (bad != 0) {
                    return new Status(State.UNAVAILABLE, device.name(), "the GPU rounds differently from Java here (" + bad + " of " + SELF_TEST_SAMPLES + " noise values differ), so it would change the terrain", 0, ms);
                }
                Speed speed = measure(device);
                ms = (System.nanoTime() - t0) / 1_000_000L;
                VoxySeedGen.LOGGER.info("Noviux SeedGen: {}: {} million noise values/s, one processor thread {} million/s", device.card().describe(), Math.round(speed.gpu / 1e6), Math.round(speed.thread / 1e6));
                int workers = VoxySeedGenConfig.get().workers();
                if (!speed.worthIt(workers)) {
                    return new Status(State.UNAVAILABLE, device.name(), device.card().describe() + " is slower at this than the " + workers + " worker threads of the processor", SELF_TEST_SAMPLES, ms);
                }
                return new Status(State.READY, device.name(), device.card().describe(), SELF_TEST_SAMPLES, ms);
            }
        }

        /** noise values a second on the whole GPU and on one thread of the processor */
        private record Speed(double gpu, double thread) {
            /**
             * The workers take turns on the GPU, so its speed is a limit for all of them together, while the noise is about half of what they do. Below half of what they manage
             * themselves it would hold them up (graphics inside a processor, very old cards).
             */
            boolean worthIt(int workers) {
                return this.gpu > 0.5D * workers * this.thread;
            }
        }

        /** the shape of the real work: many noise values for each column, one number back */
        private static Speed measure(novigen.gpu.GpuDevice device) {
            novigen.util.OpenSimplexNoise noise = new novigen.util.OpenSimplexNoise(0x5EEDC0DEL);
            int values = 60, width = 256, sample = 4096;
            Random r = new Random(7L);
            float[] scales = new float[values], offX = new float[values], offZ = new float[values];
            for (int i = 0; i < values; i++) {
                scales[i] = 3.0F + r.nextInt(900);
                offX[i] = r.nextInt(600) - 300;
                offZ[i] = r.nextInt(600) - 300;
            }
            long gpu = Long.MAX_VALUE, thread = Long.MAX_VALUE;
            try (novigen.gpu.GpuSimplex2 kernel = new novigen.gpu.GpuSimplex2(device, noise)) {
                for (int round = 0; round < 6; round++) {
                    long started = System.nanoTime();
                    kernel.columnSums(scales, offX, offZ, 100_000, -250_000, width);
                    gpu = Math.min(gpu, System.nanoTime() - started);
                }
            }
            float sum = 0.0F;
            for (int round = 0; round < 6; round++) {
                long started = System.nanoTime();
                for (int i = 0; i < sample; i++) sum += novigen.gpu.GpuSimplex2.cpuColumnSum(noise, scales, offX, offZ, 100_000 + i % width, -250_000 + i / width);
                thread = Math.min(thread, System.nanoTime() - started);
            }
            if (Float.isNaN(sum)) throw new IllegalStateException("noise that is not a number");
            return new Speed(values * (double) (width * width) * 1e9 / gpu, values * (double) sample * 1e9 / thread);
        }

        /** Novigen's own height noise on the GPU against Java, over points the terrain really samples. Returns how many values differ. */
        private static int selfTest(novigen.gpu.GpuDevice device) {
            novigen.util.OpenSimplexNoise noise = new novigen.util.OpenSimplexNoise(0x5EEDC0DEL);
            Random r = new Random(0xA9F0L);
            float[] scales = { 3.1f, 7f, 12f, 19f, 37f, 55f, 120f, 250f, 900f, 1500f };
            float[] xs = new float[SELF_TEST_SAMPLES];
            float[] ys = new float[SELF_TEST_SAMPLES];
            for (int i = 0; i < SELF_TEST_SAMPLES; i++) {
                float scale = scales[r.nextInt(scales.length)];
                xs[i] = (r.nextInt(60_000_000) - 30_000_000) / scale + 17.0f;
                ys[i] = (r.nextInt(60_000_000) - 30_000_000) / scale - 91.0f;
            }
            int bad = 0;
            try (novigen.gpu.GpuSimplex2 kernel = new novigen.gpu.GpuSimplex2(device, noise)) {
                float[] gpu = kernel.noise2(xs, ys);
                for (int i = 0; i < SELF_TEST_SAMPLES; i++) {
                    if (Float.floatToRawIntBits(noise.noise2(xs[i], ys[i])) != Float.floatToRawIntBits(gpu[i])) bad++;
                }
            }
            return bad;
        }
    }
}
