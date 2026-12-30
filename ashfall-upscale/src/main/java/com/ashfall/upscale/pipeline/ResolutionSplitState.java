package com.ashfall.upscale.pipeline;

/**
 * Manages the World-vs-UI resolution split so Minecraft 26.4 renders 3D world geometry +
 * Ashfall-LOD terrain into a scaled {@code renderW x renderH} target while
 * {@code GuiGraphicsExtractor} renders all HUD, text, and screens at 100% native
 * {@code displayW x displayH} (e.g. 5120x1440 ultrawide).
 */
public final class ResolutionSplitState {

    public enum Stage {
        IDLE,
        WORLD_AND_LOD_RENDER,
        UPSCALING,
        NATIVE_UI_RENDER
    }

    private int displayWidth;
    private int displayHeight;
    private int renderWidth;
    private int renderHeight;
    private UpscaleQuality quality = UpscaleQuality.QUALITY;
    private boolean upscalingEnabled = false;
    private Stage stage = Stage.IDLE;

    // Vulkan handles for the low-res world color/depth targets owned by the active pipeline
    private VulkanImageRef worldColorTarget = VulkanImageRef.EMPTY;
    private VulkanImageRef worldDepthTarget = VulkanImageRef.EMPTY;
    private VulkanImageRef nativeOutputTarget = VulkanImageRef.EMPTY;

    /**
     * Recomputes render dimensions from native display dimensions and active quality preset.
     *
     * @return true if render or display dimensions changed
     */
    public boolean updateDimensions(int displayWidth, int displayHeight, UpscaleQuality quality, boolean enabled) {
        if (displayWidth <= 0 || displayHeight <= 0) {
            return false;
        }
        UpscaleQuality effectiveQuality = quality == null ? UpscaleQuality.NATIVE_AA : quality;
        UpscaleQuality.RenderResolution res = enabled
                ? effectiveQuality.computeRenderResolution(displayWidth, displayHeight)
                : new UpscaleQuality.RenderResolution(displayWidth, displayHeight);

        boolean changed = this.displayWidth != displayWidth
                || this.displayHeight != displayHeight
                || this.renderWidth != res.width()
                || this.renderHeight != res.height()
                || this.quality != effectiveQuality
                || this.upscalingEnabled != enabled;

        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.renderWidth = res.width();
        this.renderHeight = res.height();
        this.quality = effectiveQuality;
        this.upscalingEnabled = enabled;
        return changed;
    }

    public void attachRenderTargets(
            VulkanImageRef worldColorTarget,
            VulkanImageRef worldDepthTarget,
            VulkanImageRef nativeOutputTarget
    ) {
        this.worldColorTarget = worldColorTarget == null ? VulkanImageRef.EMPTY : worldColorTarget;
        this.worldDepthTarget = worldDepthTarget == null ? VulkanImageRef.EMPTY : worldDepthTarget;
        this.nativeOutputTarget = nativeOutputTarget == null ? VulkanImageRef.EMPTY : nativeOutputTarget;
    }

    /**
     * Begins the 3D world + Ashfall-LOD pass at {@code renderWidth x renderHeight} with Halton jitter enabled.
     */
    public void beginWorldPass(HaltonJitter jitter, LodDepthBridge lodBridge) {
        this.stage = Stage.WORLD_AND_LOD_RENDER;
        if (jitter != null) {
            jitter.enterScope(HaltonJitter.RenderPassScope.WORLD_AND_LOD);
        }
        if (lodBridge != null && lodBridge.isAvailable()) {
            if (upscalingEnabled && worldColorTarget.isPresent() && worldDepthTarget.isPresent()) {
                lodBridge.setRenderTargetOverride(
                        worldColorTarget.vkImage(), worldColorTarget.vkImageView(),
                        worldDepthTarget.vkImage(), worldDepthTarget.vkImageView(),
                        renderWidth, renderHeight
                );
            } else {
                lodBridge.clearRenderTargetOverride();
            }
            if (jitter != null) {
                lodBridge.setCameraJitter(jitter.activeJitterX(), jitter.activeJitterY(), renderWidth, renderHeight);
            }
        }
    }

    /**
     * Ends the world pass and enters upscaling ({@code renderW x renderH -> displayW x displayH}).
     */
    public void beginUpscalePass(HaltonJitter jitter) {
        this.stage = Stage.UPSCALING;
        if (jitter != null) {
            jitter.enterScope(HaltonJitter.RenderPassScope.IDLE);
        }
    }

    /**
     * Transitions to crisp 100% native {@code displayW x displayH} rendering for
     * Minecraft 26.4 {@code GuiGraphicsExtractor} HUD, menus, and first-person overlays.
     */
    public void beginNativeUiPass(HaltonJitter jitter, boolean isHandPass) {
        this.stage = Stage.NATIVE_UI_RENDER;
        if (jitter != null) {
            jitter.enterScope(isHandPass ? HaltonJitter.RenderPassScope.HAND : HaltonJitter.RenderPassScope.GUI_HUD);
        }
    }

    public void endFrame(HaltonJitter jitter) {
        this.stage = Stage.IDLE;
        if (jitter != null) {
            jitter.enterScope(HaltonJitter.RenderPassScope.IDLE);
        }
    }

    public int displayWidth() {
        return displayWidth;
    }

    public int displayHeight() {
        return displayHeight;
    }

    public int renderWidth() {
        return renderWidth;
    }

    public int renderHeight() {
        return renderHeight;
    }

    /** Effective viewport width for the current rendering stage. */
    public int activeViewportWidth() {
        return (stage == Stage.WORLD_AND_LOD_RENDER && upscalingEnabled) ? renderWidth : displayWidth;
    }

    /** Effective viewport height for the current rendering stage. */
    public int activeViewportHeight() {
        return (stage == Stage.WORLD_AND_LOD_RENDER && upscalingEnabled) ? renderHeight : displayHeight;
    }

    public UpscaleQuality quality() {
        return quality;
    }

    public boolean isUpscalingEnabled() {
        return upscalingEnabled;
    }

    public Stage stage() {
        return stage;
    }

    public VulkanImageRef worldColorTarget() {
        return worldColorTarget;
    }

    public VulkanImageRef worldDepthTarget() {
        return worldDepthTarget;
    }

    public VulkanImageRef nativeOutputTarget() {
        return nativeOutputTarget;
    }
}
