package com.ashfall.upscale.pipeline;

/**
 * Identifies the active upscaling backend reported in settings, F3, and diagnostic overlays.
 */
public enum UpscaleBackendType {
    FSR4_ML("AMD FSR 4 (ML)", true),
    FSR3_1("AMD FSR 3.1", true),
    DLSS_SR("NVIDIA DLSS SR", true),
    DLSS_DLAA("NVIDIA DLAA", true),
    PURE_VULKAN_FALLBACK("Ashfall Vulkan Fallback", false),
    DISABLED("Off (Native)", false);

    private final String label;
    private final boolean temporal;

    UpscaleBackendType(String label, boolean temporal) {
        this.label = label;
        this.temporal = temporal;
    }

    public String label() {
        return label;
    }

    /** Whether this backend requires temporal Halton camera jitter and motion vectors. */
    public boolean requiresTemporalInputs() {
        return temporal;
    }
}
