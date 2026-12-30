package com.ashfall.upscale.pipeline;

/**
 * Standard upscaling quality presets shared across AMD FidelityFX (FSR 3.1 / FSR 4),
 * NVIDIA Streamline (DLSS Super Resolution / DLAA), and the Pure Vulkan fallback.
 */
public enum UpscaleQuality {
    NATIVE_AA("native_aa", "Native AA (100%)", 1.0f, 0, 6),
    QUALITY("quality", "Quality (67%)", 1.5f, 1, 3),
    BALANCED("balanced", "Balanced (59%)", 1.7f, 2, 2),
    PERFORMANCE("performance", "Performance (50%)", 2.0f, 3, 1),
    ULTRA_PERFORMANCE("ultra_performance", "Ultra Performance (33%)", 3.0f, 4, 4);

    public static final int MIN_RENDER_DIM = 16;

    private final String id;
    private final String displayName;
    private final float upscaleRatio;
    private final int ffxQualityMode;
    private final int slDlssMode;

    UpscaleQuality(String id, String displayName, float upscaleRatio, int ffxQualityMode, int slDlssMode) {
        this.id = id;
        this.displayName = displayName;
        this.upscaleRatio = upscaleRatio;
        this.ffxQualityMode = ffxQualityMode;
        this.slDlssMode = slDlssMode;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** Per-dimension upscaling ratio (displayDim / renderDim), e.g. 1.5f for Quality. */
    public float upscaleRatio() {
        return upscaleRatio;
    }

    /** Render scale fraction (renderDim / displayDim), e.g. ~0.6667f for Quality. */
    public float renderScale() {
        return 1.0f / upscaleRatio;
    }

    /** Render scale percentage rounded to nearest integer (100, 67, 59, 50, 33). */
    public int renderScalePercent() {
        return Math.round(renderScale() * 100.0f);
    }

    /** Corresponding {@code FfxApiUpscaleQualityMode} enum value from {@code ffx_upscale.h}. */
    public int ffxQualityMode() {
        return ffxQualityMode;
    }

    /** Corresponding {@code sl::DLSSMode} enum value from {@code sl_dlss.h}. */
    public int slDlssMode() {
        return slDlssMode;
    }

    /**
     * Computes even-aligned render resolution for a given display resolution.
     * Ensures {@code MIN_RENDER_DIM <= renderDim <= displayDim} and prefers even dimensions
     * for 2x2 / 8x8 compute workgroup alignment.
     */
    public RenderResolution computeRenderResolution(int displayWidth, int displayHeight) {
        if (displayWidth <= 0 || displayHeight <= 0) {
            throw new IllegalArgumentException("Display dimensions must be positive: " + displayWidth + "x" + displayHeight);
        }
        if (this == NATIVE_AA) {
            return new RenderResolution(displayWidth, displayHeight);
        }
        int rw = alignEvenClamped(Math.round(displayWidth / upscaleRatio), displayWidth);
        int rh = alignEvenClamped(Math.round(displayHeight / upscaleRatio), displayHeight);
        return new RenderResolution(rw, rh);
    }

    private static int alignEvenClamped(int raw, int maxDim) {
        int clamped = Math.max(Math.min(MIN_RENDER_DIM, maxDim), Math.min(raw, maxDim));
        int even = clamped & ~1;
        if (even < Math.min(MIN_RENDER_DIM, maxDim)) {
            even = Math.min(maxDim, Math.max(clamped, 2));
        }
        return Math.max(1, even);
    }

    public UpscaleQuality next() {
        UpscaleQuality[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public record RenderResolution(int width, int height) {
    }
}
