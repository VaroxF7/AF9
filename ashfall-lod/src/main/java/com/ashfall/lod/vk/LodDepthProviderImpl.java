package com.ashfall.lod.vk;

import com.ashfall.lod.api.LodDepthProvider;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe implementation of {@link LodDepthProvider} bridging Ashfall LOD's fused
 * Vanilla + LOD Reverse-Z depth, reactive mask, and unjittered camera matrices to
 * {@code ashfall-upscale} (FSR 3.1/4 &amp; DLSS SR).
 */
public final class LodDepthProviderImpl implements LodDepthProvider {

    private final AtomicReference<DepthSnapshot> latestSnapshot = new AtomicReference<>(DepthSnapshot.inactive());
    private volatile boolean active = false;

    // Camera jitter injected by ashfall-upscale's HaltonJitter
    private volatile float jitterPixelsX = 0.0f;
    private volatile float jitterPixelsY = 0.0f;
    private volatile int jitterRenderWidth = 0;
    private volatile int jitterRenderHeight = 0;

    // Optional render target override injected by ashfall-upscale when rendering at scaled resolution
    private volatile long overrideColorImage = 0L;
    private volatile long overrideColorImageView = 0L;
    private volatile long overrideDepthImage = 0L;
    private volatile long overrideDepthImageView = 0L;
    private volatile int overrideWidth = 0;
    private volatile int overrideHeight = 0;

    @Override
    public boolean isActive() {
        return active && latestSnapshot.get().hasValidDepth();
    }

    @Override
    public DepthSnapshot captureFrameDepth() {
        if (!active) {
            return DepthSnapshot.inactive();
        }
        return latestSnapshot.get();
    }

    @Override
    public void setCameraJitter(float jitterPixelsX, float jitterPixelsY, int renderWidth, int renderHeight) {
        this.jitterPixelsX = jitterPixelsX;
        this.jitterPixelsY = jitterPixelsY;
        this.jitterRenderWidth = Math.max(0, renderWidth);
        this.jitterRenderHeight = Math.max(0, renderHeight);
    }

    @Override
    public void setRenderTargetOverride(
            long colorVkImage,
            long colorVkImageView,
            long depthVkImage,
            long depthVkImageView,
            int width,
            int height
    ) {
        // Explicit contract confirmed with @upscaler (#10): all-zeros clears the override
        if (colorVkImage == 0L && colorVkImageView == 0L && depthVkImage == 0L && depthVkImageView == 0L
                && width <= 0 && height <= 0) {
            this.overrideColorImage = 0L;
            this.overrideColorImageView = 0L;
            this.overrideDepthImage = 0L;
            this.overrideDepthImageView = 0L;
            this.overrideWidth = 0;
            this.overrideHeight = 0;
            return;
        }
        this.overrideColorImage = colorVkImage;
        this.overrideColorImageView = colorVkImageView;
        this.overrideDepthImage = depthVkImage;
        this.overrideDepthImageView = depthVkImageView;
        this.overrideWidth = Math.max(0, width);
        this.overrideHeight = Math.max(0, height);
    }

    public boolean hasRenderTargetOverride() {
        return overrideColorImage != 0L && overrideDepthImage != 0L && overrideWidth > 0 && overrideHeight > 0;
    }

    public long overrideColorImage() { return overrideColorImage; }
    public long overrideColorImageView() { return overrideColorImageView; }
    public long overrideDepthImage() { return overrideDepthImage; }
    public long overrideDepthImageView() { return overrideDepthImageView; }
    public int overrideWidth() { return overrideWidth; }
    public int overrideHeight() { return overrideHeight; }

    public float jitterPixelsX() { return jitterPixelsX; }
    public float jitterPixelsY() { return jitterPixelsY; }
    public int jitterRenderWidth() { return jitterRenderWidth; }
    public int jitterRenderHeight() { return jitterRenderHeight; }

    /**
     * Converts pixel-space Halton jitter into NDC translation {@code (ndcX, ndcY)} ready to
     * apply to the projection matrix's {@code [2][0]} and {@code [2][1]} entries.
     */
    public float[] computeNdcJitterOffset(int viewportWidth, int viewportHeight) {
        int w = jitterRenderWidth > 0 ? jitterRenderWidth : viewportWidth;
        int h = jitterRenderHeight > 0 ? jitterRenderHeight : viewportHeight;
        if (w <= 0 || h <= 0) {
            return new float[] { 0.0f, 0.0f };
        }
        return new float[] {
                (2.0f * jitterPixelsX) / w,
                (2.0f * jitterPixelsY) / h
        };
    }

    public void publishFrameSnapshot(DepthSnapshot snapshot) {
        this.latestSnapshot.set(snapshot);
        this.active = snapshot != null && snapshot.hasValidDepth();
    }

    public void reset() {
        this.active = false;
        this.latestSnapshot.set(DepthSnapshot.inactive());
    }
}
