package com.ashfall.upscale.pipeline;

/**
 * Per-frame GPU resources and camera parameters fed into {@link IVulkanUpscaler#dispatch(UpscaleFrameInputs)}.
 *
 * <p>All matrices are 16-float column-major and unjittered. The view-projections map positions relative to
 * the <em>current</em> camera to clip space, also {@code prevViewProj} (it contains the camera movement).
 * Clip space is the game's: reverse Z from 1 (near) to 0 (far), and texture row 0 is at y = -1.
 *
 * <p>Images are in {@code VK_IMAGE_LAYOUT_GENERAL} and must be left there. The command buffer is outside a
 * render pass and only used for upscaling, so bound state does not have to be restored. Motion vectors have
 * render resolution and hold previous minus current position in UV units; {@code motionVectorScale} converts
 * them to render pixels. Jitter is in render pixels, positive towards higher texel coordinates.
 */
public record UpscaleFrameInputs(
        long vkCommandBuffer,
        VulkanImageRef colorInput,
        VulkanImageRef depthInput,
        VulkanImageRef motionVectors,
        VulkanImageRef reactiveMask,
        VulkanImageRef transparencyAndComposition,
        VulkanImageRef outputColor,
        int renderWidth,
        int renderHeight,
        int displayWidth,
        int displayHeight,
        float jitterOffsetX,
        float jitterOffsetY,
        float motionVectorScaleX,
        float motionVectorScaleY,
        float frameTimeDeltaMs,
        float preExposure,
        float cameraNear,
        float cameraFar,
        float cameraFovYRadians,
        boolean reverseZ,
        boolean hdrInput,
        boolean cameraReset,
        boolean enableSharpening,
        float sharpness,
        float[] projection,
        float[] currViewProj,
        float[] currInvViewProj,
        float[] prevViewProj,
        float[] cameraPos,
        float[] cameraUp,
        float[] cameraRight,
        float[] cameraFwd,
        long frameIndex
) {
    public boolean hasRequiredTargets() {
        return vkCommandBuffer != 0L
                && colorInput != null && colorInput.isPresent()
                && outputColor != null && outputColor.isPresent();
    }
}
