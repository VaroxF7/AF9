package com.ashfall.upscale.pipeline;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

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

        float[] identity = {
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1
        };

        // GUI_HUD scope must NOT apply jitter
        jitter.enterScope(HaltonJitter.RenderPassScope.GUI_HUD);
        assertEquals(0.0f, jitter.activeJitterX());
        assertEquals(0.0f, jitter.activeJitterY());
        float[] guiMat = Arrays.copyOf(identity, 16);
        assertFalse(jitter.applyToProjectionMatrix(guiMat, 3414, 960, true));
        assertArrayEquals(identity, guiMat, 1e-7f);

        // HAND scope must NOT apply jitter
        jitter.enterScope(HaltonJitter.RenderPassScope.HAND);
        assertEquals(0.0f, jitter.activeJitterX());
        assertEquals(0.0f, jitter.activeJitterY());
        float[] handMat = Arrays.copyOf(identity, 16);
        assertFalse(jitter.applyToProjectionMatrix(handMat, 3414, 960, true));
        assertArrayEquals(identity, handMat, 1e-7f);

        // WORLD_AND_LOD scope MUST apply exact NDC jitter offsets to column 2 (m[8], m[9])
        jitter.enterScope(HaltonJitter.RenderPassScope.WORLD_AND_LOD);
        assertEquals(-0.25f, jitter.activeJitterX(), 1e-6f);
        assertEquals((2.0f / 3.0f) - 0.5f, jitter.activeJitterY(), 1e-6f);
        float[] worldMat = Arrays.copyOf(identity, 16);
        assertTrue(jitter.applyToProjectionMatrix(worldMat, 3414, 960, true));
        assertEquals(2.0f * jitter.activeJitterX() / 3414.0f, worldMat[8], 1e-7f);
        assertEquals(-2.0f * jitter.activeJitterY() / 960.0f, worldMat[9], 1e-7f);
    }
}
