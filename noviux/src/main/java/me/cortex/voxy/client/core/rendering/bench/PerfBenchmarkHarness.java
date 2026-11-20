package me.cortex.voxy.client.core.rendering.bench;

import me.cortex.voxy.common.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Locale;

/**
 * Zero-allocation rolling timing ring buffer for tracking P50/P95/P99 frame/pass timings
 * and exporting optional benchmark CSV rows via -Dnoviux.benchCsv=<path>.
 */
public final class PerfBenchmarkHarness {
    public static final int DEFAULT_CAPACITY = 256;

    public record Stats(int count, double avgMs, double p50Ms, double p95Ms, double p99Ms, double maxMs) {
        public String formatSummary(String label) {
            return String.format(
                    Locale.ROOT,
                    "%s (n=%d): avg=%.3fms p50=%.3fms p95=%.3fms p99=%.3fms max=%.3fms",
                    label, this.count, this.avgMs, this.p50Ms, this.p95Ms, this.p99Ms, this.maxMs
            );
        }
    }

    private final long[] ring;
    private final long[] scratch;
    private int writeIndex;
    private int count;

    public PerfBenchmarkHarness() {
        this(DEFAULT_CAPACITY);
    }

    public PerfBenchmarkHarness(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be > 0");
        }
        this.ring = new long[capacity];
        this.scratch = new long[capacity];
    }

    public void recordSampleNanos(long nanos) {
        long clamped = Math.max(0L, nanos);
        this.ring[this.writeIndex] = clamped;
        this.writeIndex = (this.writeIndex + 1) % this.ring.length;
        if (this.count < this.ring.length) {
            this.count++;
        }
    }

    public Stats snapshot() {
        int n = this.count;
        if (n == 0) {
            return new Stats(0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }
        System.arraycopy(this.ring, 0, this.scratch, 0, n);
        Arrays.sort(this.scratch, 0, n);
        long sum = 0L;
        for (int i = 0; i < n; i++) {
            sum += this.scratch[i];
        }
        double avgMs = (sum / (double) n) / 1.0e6;
        double p50Ms = this.scratch[percentileIndex(n, 0.50)] / 1.0e6;
        double p95Ms = this.scratch[percentileIndex(n, 0.95)] / 1.0e6;
        double p99Ms = this.scratch[percentileIndex(n, 0.99)] / 1.0e6;
        double maxMs = this.scratch[n - 1] / 1.0e6;
        return new Stats(n, avgMs, p50Ms, p95Ms, p99Ms, maxMs);
    }

    private static int percentileIndex(int n, double q) {
        int idx = (int) Math.ceil(q * n) - 1;
        return Math.max(0, Math.min(n - 1, idx));
    }

    public void reset() {
        this.writeIndex = 0;
        this.count = 0;
        Arrays.fill(this.ring, 0L);
    }

    public static void writeCsvIfConfigured(String backendName, Stats stats) {
        String outProp = System.getProperty("noviux.benchCsv");
        if (outProp == null || outProp.isBlank()) {
            return;
        }
        try {
            writeCsv(Path.of(outProp), backendName, stats);
        } catch (IOException e) {
            Logger.error("Failed to write PerfBenchmarkHarness CSV to " + outProp, e);
        }
    }

    public static void writeCsv(Path out, String backendName, Stats stats) throws IOException {
        Path parent = out.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        boolean writeHeader = !Files.exists(out) || Files.size(out) == 0L;
        StringBuilder sb = new StringBuilder();
        if (writeHeader) {
            sb.append("backend,samples,avg_ms,p50_ms,p95_ms,p99_ms,max_ms\n");
        }
        sb.append(String.format(
                Locale.ROOT,
                "%s,%d,%.4f,%.4f,%.4f,%.4f,%.4f\n",
                backendName, stats.count(), stats.avgMs(), stats.p50Ms(), stats.p95Ms(), stats.p99Ms(), stats.maxMs()
        ));
        Files.writeString(
                out,
                sb.toString(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        );
    }
}
