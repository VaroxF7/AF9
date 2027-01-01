package com.ashfall.upscale.pipeline;

import org.joml.Matrix4f;

/**
 * Deterministic Halton(2, 3) subpixel camera jitter generator for temporal upscalers
 * (AMD FSR 3.1 / FSR 4 ML and NVIDIA DLSS SR / DLAA).
 *
 * <p>Jitter is strictly scoped to {@link RenderPassScope#WORLD_AND_LOD} and returns
 * {@code (0, 0)} during {@link RenderPassScope#HAND}, {@link RenderPassScope#GUI_HUD},
 * and {@link RenderPassScope#IDLE} so HUD, screens, and first-person hand rendering
 * remain razor-sharp and completely jitter-free.
 */
public final class HaltonJitter {

    public static final int MIN_PHASE_COUNT = 8;
    public static final int MAX_PHASE_COUNT = 128;

    public enum RenderPassScope {
        IDLE,
        WORLD_AND_LOD,
        HAND,
        GUI_HUD
    }

    private long frameIndex = 0L;
    private int phaseCount = MIN_PHASE_COUNT;
    private float currentJitterX = 0.0f;
    private float currentJitterY = 0.0f;
    private RenderPassScope activeScope = RenderPassScope.IDLE;

    /**
     * Computes a deterministic 1-indexed radical inverse in {@code [0, 1)} for the given base.
     */
    public static float halton(int oneBasedIndex, int base) {
        if (oneBasedIndex <= 0) {
            throw new IllegalArgumentException("Halton index must be >= 1, got " + oneBasedIndex);
        }
        if (base < 2) {
            throw new IllegalArgumentException("Halton base must be >= 2, got " + base);
        }
        float f = 1.0f;
        float r = 0.0f;
        int i = oneBasedIndex;
        while (i > 0) {
            f /= (float) base;
            r += f * (float) (i % base);
            i /= base;
        }
        return r;
    }

    /**
     * Standard temporal upscaler phase count: {@code ceil(basePhaseCount * (displayW / renderW)^2)},
     * matching AMD FidelityFX FSR and NVIDIA DLSS guidelines (8 phases at 1.0x, 18 at 1.5x, 32 at 2.0x).
     */
    public static int computePhaseCount(int renderWidth, int displayWidth) {
        if (renderWidth <= 0 || displayWidth <= 0) {
            return MIN_PHASE_COUNT;
        }
        double ratio = (double) displayWidth / (double) renderWidth;
        int phases = (int) Math.ceil(8.0 * ratio * ratio);
        return Math.max(MIN_PHASE_COUNT, Math.min(MAX_PHASE_COUNT, phases));
    }

    /**
     * Computes the pixel-space jitter offset in {@code [-0.5, +0.5]} for a given frame index and phase length.
     */
    public static JitterSample sample(long frameIndex, int phaseCount) {
        int clampedPhase = Math.max(MIN_PHASE_COUNT, Math.min(MAX_PHASE_COUNT, phaseCount));
        int phaseIdx = (int) Math.floorMod(frameIndex, clampedPhase);
        int oneBased = phaseIdx + 1;
        float jx = halton(oneBased, 2) - 0.5f;
        float jy = halton(oneBased, 3) - 0.5f;
        return new JitterSample(jx, jy, phaseIdx, clampedPhase);
    }

    /**
     * Advances to the next frame and updates the active jitter sample.
     */
    public JitterSample advanceFrame(int renderWidth, int displayWidth, boolean temporalEnabled) {
        this.phaseCount = computePhaseCount(renderWidth, displayWidth);
        if (!temporalEnabled) {
            this.currentJitterX = 0.0f;
            this.currentJitterY = 0.0f;
            return new JitterSample(0.0f, 0.0f, 0, this.phaseCount);
        }
        JitterSample sample = sample(this.frameIndex, this.phaseCount);
        this.currentJitterX = sample.x();
        this.currentJitterY = sample.y();
        this.frameIndex++;
        return sample;
    }

    public void reset() {
        this.frameIndex = 0L;
        this.currentJitterX = 0.0f;
        this.currentJitterY = 0.0f;
        this.activeScope = RenderPassScope.IDLE;
    }

    public void enterScope(RenderPassScope scope) {
        this.activeScope = scope == null ? RenderPassScope.IDLE : scope;
    }

    public RenderPassScope activeScope() {
        return activeScope;
    }

    public boolean isWorldCameraPassActive() {
        return activeScope == RenderPassScope.WORLD_AND_LOD;
    }

    /** Returns active X jitter in pixels (strictly 0 outside {@link RenderPassScope#WORLD_AND_LOD}). */
    public float activeJitterX() {
        return isWorldCameraPassActive() ? currentJitterX : 0.0f;
    }

    /** Returns active Y jitter in pixels (strictly 0 outside {@link RenderPassScope#WORLD_AND_LOD}). */
    public float activeJitterY() {
        return isWorldCameraPassActive() ? currentJitterY : 0.0f;
    }

    /** Raw frame X jitter passed to upscaler dispatch descriptors (in pixels). */
    public float frameJitterX() {
        return currentJitterX;
    }

    /** Raw frame Y jitter passed to upscaler dispatch descriptors (in pixels). */
    public float frameJitterY() {
        return currentJitterY;
    }

    public int phaseCount() {
        return phaseCount;
    }

    public long frameIndex() {
        return frameIndex;
    }

    /**
     * Shifts the rendered image by the active jitter: the returned projection moves everything by
     * {@code (jitterX, jitterY)} pixels in texture space, which is what the upscalers expect to be told.
     *
     * <p>The shift is applied after the projection (clip.xy += offset * clip.w), so it is also right when
     * view bobbing or the nausea effect is baked into the matrix. Texture row 0 is NDC y = -1 in the game's
     * Vulkan backend, hence the same sign on both axes.
     *
     * @return a jittered copy, or {@code projection} itself when no jitter is active
     */
    public Matrix4f applyToProjection(Matrix4f projection, int renderWidth, int renderHeight) {
        float x = activeJitterX();
        float y = activeJitterY();
        if ((x == 0.0f && y == 0.0f) || renderWidth <= 0 || renderHeight <= 0) {
            return projection;
        }
        return new Matrix4f()
                .translation(2.0f * x / renderWidth, 2.0f * y / renderHeight, 0.0f)
                .mul(projection);
    }

    public record JitterSample(float x, float y, int phaseIndex, int phaseCount) {
    }
}
