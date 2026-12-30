package com.ashfall.upscale.pipeline;

/**
 * Per-frame GPU resources and camera parameters fed into {@link IVulkanUpscaler#dispatch(UpscaleFrameInputs)}.
 * All matrices are 16-float column-major unjittered world/clip matrices.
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
