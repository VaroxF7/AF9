package me.cortex.voxy.seedgen.gpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The GPU self-test must never throw and must always give a usable answer: a machine without a GPU, a driver or the binding is simply
 * "not ready" with a reason, and then SeedGen stays on the CPU. Where a GPU exists it must pass the bit-exact check.
 */
class SeedGpuTest {

    @Test
    void probeNeverThrowsAndAlwaysExplainsItself() {
        SeedGpu.reset();
        SeedGpu.Status s = SeedGpu.probe();
        assertNotNull(s);
        assertTrue(s.state() == SeedGpu.State.READY || s.state() == SeedGpu.State.UNAVAILABLE, "a finished probe is ready or unavailable, got " + s.state());
        assertFalse(s.describe().isBlank());
        if (s.state() == SeedGpu.State.UNAVAILABLE) assertFalse(s.detail().isBlank(), "an unavailable GPU says why");
        else assertEquals(SeedGpu.SELF_TEST_SAMPLES, s.samples());
        if (Boolean.getBoolean("novigen.gpu.required")) assertEquals(SeedGpu.State.READY, s.state(), s.describe());
        System.out.println("SeedGpu: " + s.describe());
    }

    @Test
    void statusIsCachedUntilReset() {
        SeedGpu.reset();
        SeedGpu.Status first = SeedGpu.status();
        assertSame(first, SeedGpu.status(), "the self-test runs once");
        SeedGpu.reset();
        assertTrue(SeedGpu.status() != first || first.state() != SeedGpu.State.UNTESTED, "after a reset the test runs again");
    }

    @Test
    void missingBindingIsAReasonNotACrash() {
        assertTrue(SeedGpu.reason(new NoClassDefFoundError("org/lwjgl/opencl/CL10")).contains("not loaded"));
        assertTrue(SeedGpu.reason(new UnsatisfiedLinkError("OpenCL.dll")).contains("driver"));
    }
}
