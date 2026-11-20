package me.cortex.voxy.client.core.rendering.bench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PerfBenchmarkHarnessTest {

    @Test
    void percentilesAndWraparoundTrackSamplesAccurately() {
        PerfBenchmarkHarness harness = new PerfBenchmarkHarness(100);
        assertEquals(0, harness.snapshot().count());

        // Overfill 150 samples so the ring wraps and holds [51..150] ms
        for (int i = 1; i <= 150; i++) {
            harness.recordSampleNanos(i * 1_000_000L);
        }
        var stats = harness.snapshot();
        assertEquals(100, stats.count());
        assertEquals(100.5, stats.avgMs(), 0.01);
        assertEquals(100.0, stats.p50Ms(), 0.01);
        assertEquals(145.0, stats.p95Ms(), 0.01);
        assertEquals(149.0, stats.p99Ms(), 0.01);
        assertEquals(150.0, stats.maxMs(), 0.01);

        harness.reset();
        assertEquals(0, harness.snapshot().count());
    }
}
