package com.ashfall.lod.api;

import java.util.Arrays;

/**
 * Exposes fused Vanilla + LOD Reverse-Z depth, camera projection matrices, and reactive masks
 * for downstream temporal upscalers (AMD FSR 3.1/4, NVIDIA DLSS SR via {@code ashfall-upscale}).
 *
 * <p>Clean-room Ashfall API. Thread-safe for cross-mod integration via {@link LodDepthProviderRegistry}.
 */
public interface LodDepthProvider {

    /** Vulkan format constant {@code VK_FORMAT_D32_SFLOAT}. */
    int VK_FORMAT_D32_SFLOAT = 126;

    /** Vulkan layout constant {@code VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL}. */
    int VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL = 5;

    /** Vulkan layout constant {@code VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL}. */
    int VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL = 3;

    /**
     * @return {@code true} if the LOD renderer is initialized and produced valid fused depth this frame.
     */
    boolean isActive();

    /**
     * Captures an immutable snapshot of the current frame's fused Vanilla + LOD Reverse-Z depth
     * and unjittered motion-vector matrices.
     *
     * @return snapshot with {@code fusedDepthVkImage == 0L} when inactive.
     */
    DepthSnapshot captureFrameDepth();

    /**
     * Applies sub-pixel Halton camera jitter (in pixel units, typically {@code [-0.5, 0.5]}) and
     * current world render resolution so LOD projection matches vanilla world rendering 1:1.
     */
    void setCameraJitter(float jitterPixelsX, float jitterPixelsY, int renderWidth, int renderHeight);

    /**
     * Redirects LOD rendering into the upscaler's internal {@code renderW x renderH} color and
     * Reverse-Z depth targets prior to upscale dispatch.
     *
     * <p>Passing {@code (0L, 0L, 0L, 0L, 0, 0)} clears the override and restores Blaze3D's
     * default swapchain/world targets when upscaling is disabled.
     */
    void setRenderTargetOverride(
            long colorVkImage,
            long colorVkImageView,
            long depthVkImage,
            long depthVkImageView,
            int width,
            int height
    );

    /**
     * Immutable per-frame depth & matrix handoff snapshot for upscaler motion-vector generation.
     *
     * <p>Matrices are 16-float column-major <strong>unjittered</strong> view-projection transforms
     * so computed screen-space motion vectors exclude sub-pixel jitter deltas.
     */
    record DepthSnapshot(
            long fusedDepthVkImage,
            long fusedDepthVkImageView,
            int depthVkFormat,
            int depthVkImageLayout,
            long lodReactiveMaskVkImage,
            long lodReactiveMaskVkImageView,
            int width,
            int height,
            float nearPlane,
            float farPlane,
            boolean reverseZ,
            float[] currViewProj,
            float[] currInvViewProj,
            float[] prevViewProj,
            float jitterOffsetX,
            float jitterOffsetY,
            long renderCompleteTimelineSemaphore,
            long renderCompleteTimelineValue,
            long frameIndex
    ) {
        public DepthSnapshot {
            currViewProj = currViewProj == null ? identityMatrix() : Arrays.copyOf(currViewProj, 16);
            currInvViewProj = currInvViewProj == null ? identityMatrix() : Arrays.copyOf(currInvViewProj, 16);
            prevViewProj = prevViewProj == null ? identityMatrix() : Arrays.copyOf(prevViewProj, 16);
        }

        public boolean hasValidDepth() {
            return fusedDepthVkImage != 0L && fusedDepthVkImageView != 0L && width > 0 && height > 0;
        }

        public static DepthSnapshot inactive() {
            return new DepthSnapshot(
                    0L, 0L,
                    VK_FORMAT_D32_SFLOAT,
                    VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                    0L, 0L,
                    0, 0,
                    0.05f, 16384.0f,
                    true,
                    identityMatrix(), identityMatrix(), identityMatrix(),
                    0.0f, 0.0f,
                    0L, 0L,
                    0L
            );
        }

        private static float[] identityMatrix() {
            return new float[] {
                    1f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f,
                    0f, 0f, 1f, 0f,
                    0f, 0f, 0f, 1f
            };
        }
    }
}
