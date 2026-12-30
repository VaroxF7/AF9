package com.ashfall.upscale.pipeline;

/**
 * Unified Vulkan Upscaler Hardware Abstraction Layer (HAL) for Ashfall.
 * Implemented by:
 * <ul>
 *   <li>Phase A: {@code FfxVulkanUpscaler} (AMD FidelityFX SDK 2.x — FSR 3.1 / FSR 4 ML via Java 25 FFM)</li>
 *   <li>Phase A Fallback: {@code PureVulkanFsrFallback} (clean-room SPIR-V compute EASU + RCAS)</li>
 *   <li>Phase B: {@code DlssVulkanUpscaler} (NVIDIA Streamline Manual Vulkan Hooking — DLSS SR / DLAA via Java 25 FFM)</li>
 * </ul>
 */
public interface IVulkanUpscaler extends AutoCloseable {

    /** Active upscaler backend category (may upgrade dynamically, e.g. FSR 3.1 -> FSR 4 ML). */
    UpscaleBackendType backendType();

    /** Human-readable provider string (e.g. "AMD FidelityFX FSR 4.1.2 ML" or "NVIDIA Streamline DLSS 3.7"). */
    String providerName();

    /**
     * Probes hardware, driver, and native runtime availability for this upscaler without
     * allocating per-resolution GPU swap resources.
     */
    ProbeResult probe(VulkanDeviceHandles handles);

    /**
     * Initializes or recreates internal upscaler context/resources for the given render -> display split.
     */
    void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality);

    /**
     * Records upscaling compute/ML commands into {@link UpscaleFrameInputs#vkCommandBuffer()}.
     */
    DispatchMetrics dispatch(UpscaleFrameInputs inputs);

    @Override
    void close();

    record ProbeResult(
            boolean supported,
            UpscaleBackendType detectedBackend,
            String version,
            String reason
    ) {
        public static ProbeResult unsupported(UpscaleBackendType backend, String reason) {
            return new ProbeResult(false, backend, "", reason);
        }

        public static ProbeResult supported(UpscaleBackendType backend, String version, String reason) {
            return new ProbeResult(true, backend, version, reason);
        }
    }

    record DispatchMetrics(
            boolean executed,
            double gpuDispatchMs,
            UpscaleBackendType activeBackend
    ) {
        public static DispatchMetrics skipped(UpscaleBackendType backend) {
            return new DispatchMetrics(false, 0.0, backend);
        }
    }
}
