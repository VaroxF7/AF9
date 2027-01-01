package com.ashfall.upscale.pipeline;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HaltonJitterTest {

    @Test
    void haltonRadicalInverseExactValues() {
        // Base 2: 1/2, 1/4, 3/4, 1/8, 5/8, 3/8, 7/8
        assertEquals(0.5f, HaltonJitter.halton(1, 2), 1e-6f);
        assertEquals(0.25f, HaltonJitter.halton(2, 2), 1e-6f);
        assertEquals(0.75f, HaltonJitter.halton(3, 2), 1e-6f);
        assertEquals(0.125f, HaltonJitter.halton(4, 2), 1e-6f);
        assertEquals(0.625f, HaltonJitter.halton(5, 2), 1e-6f);

        // Base 3: 1/3, 2/3, 1/9, 4/9, 7/9
        assertEquals(1.0f / 3.0f, HaltonJitter.halton(1, 3), 1e-6f);
        assertEquals(2.0f / 3.0f, HaltonJitter.halton(2, 3), 1e-6f);
        assertEquals(1.0f / 9.0f, HaltonJitter.halton(3, 3), 1e-6f);
        assertEquals(4.0f / 9.0f, HaltonJitter.halton(4, 3), 1e-6f);
        assertEquals(7.0f / 9.0f, HaltonJitter.halton(5, 3), 1e-6f);
    }

    @Test
    void jitterBoundsAndZeroBiasOverFullCycle() {
        int phases = HaltonJitter.computePhaseCount(1280, 2560); // 2.0x -> 32 phases
        assertEquals(32, phases);

        double sumX = 0.0;
        double sumY = 0.0;
        for (int i = 0; i < phases; i++) {
            HaltonJitter.JitterSample s = HaltonJitter.sample(i, phases);
            assertTrue(s.x() >= -0.5f && s.x() < 0.5f, "jitterX out of [-0.5, 0.5): " + s.x());
            assertTrue(s.y() >= -0.5f && s.y() < 0.5f, "jitterY out of [-0.5, 0.5): " + s.y());
            assertEquals(i, s.phaseIndex());
            assertEquals(phases, s.phaseCount());
            sumX += s.x();
            sumY += s.y();
        }
        // Low-discrepancy sequence mean should stay tightly centered near 0
        assertTrue(Math.abs(sumX / phases) < 0.05, "Mean X biased: " + (sumX / phases));
        assertTrue(Math.abs(sumY / phases) < 0.05, "Mean Y biased: " + (sumY / phases));

        // Periodicity check
        HaltonJitter.JitterSample first = HaltonJitter.sample(0, phases);
        HaltonJitter.JitterSample wrapped = HaltonJitter.sample(phases, phases);
        assertEquals(first.x(), wrapped.x(), 1e-7f);
        assertEquals(first.y(), wrapped.y(), 1e-7f);
    }

    @Test
    void phaseCountFollowsFidelityFxFormula() {
        assertEquals(8, HaltonJitter.computePhaseCount(1920, 1920));   // 1.0x -> 8
        assertEquals(18, HaltonJitter.computePhaseCount(1280, 1920));  // 1.5x -> 18
        assertEquals(32, HaltonJitter.computePhaseCount(960, 1920));   // 2.0x -> 32
        assertEquals(72, HaltonJitter.computePhaseCount(640, 1920));   // 3.0x -> 72
        assertEquals(128, HaltonJitter.computePhaseCount(100, 1920));  // clamped at 128
    }

    @Test
    void jitterAppliedOnlyToWorldScopeAndNeverToGuiOrHand() {
        HaltonJitter jitter = new HaltonJitter();
        // Frame 1 (index 1 -> halton(2,2)-0.5 = -0.25, halton(2,3)-0.5 = +1/6) -> both non-zero
        jitter.advanceFrame(3414, 5120, true);
        jitter.advanceFrame(3414, 5120, true);

        // A real perspective matrix plus the kind of bobbing the game bakes into the projection
        Matrix4f projection = new Matrix4f()
                .perspective(1.2f, 3414.0f / 960.0f, 2000.0f, 0.05f, true)
                .rotateZ(0.02f)
                .translate(0.01f, -0.03f, 0.0f);

        for (HaltonJitter.RenderPassScope scope : List.of(
                HaltonJitter.RenderPassScope.GUI_HUD, HaltonJitter.RenderPassScope.HAND)) {
            jitter.enterScope(scope);
            assertEquals(0.0f, jitter.activeJitterX());
            assertEquals(0.0f, jitter.activeJitterY());
            assertSame(projection, jitter.applyToProjection(projection, 3414, 960));
        }

        jitter.enterScope(HaltonJitter.RenderPassScope.WORLD_AND_LOD);
        assertEquals(-0.25f, jitter.activeJitterX(), 1e-6f);
        assertEquals((2.0f / 3.0f) - 0.5f, jitter.activeJitterY(), 1e-6f);

        Matrix4f untouched = new Matrix4f(projection);
        Matrix4f jittered = jitter.applyToProjection(projection, 3414, 960);
        assertEquals(untouched, projection, "the game reuses its matrix, it must not change");

        // Whatever the depth, the picture moves by exactly the jitter that FSR is told, in texture pixels
        for (float distance : new float[]{0.5f, 20.0f, 900.0f}) {
            Vector4f point = new Vector4f(0.3f * distance, -0.2f * distance, -distance, 1.0f);
            Vector4f before = projection.transform(new Vector4f(point));
            Vector4f after = jittered.transform(new Vector4f(point));
            assertEquals(-0.25f, (after.x / after.w - before.x / before.w) * 0.5f * 3414.0f, 5e-3f);
            assertEquals(1.0f / 6.0f, (after.y / after.w - before.y / before.w) * 0.5f * 960.0f, 5e-3f);
            assertEquals(before.z / before.w, after.z / after.w, 1e-6f);
        }
    }
}
