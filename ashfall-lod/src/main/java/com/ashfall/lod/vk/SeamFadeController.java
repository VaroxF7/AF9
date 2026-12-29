package com.ashfall.lod.vk;

/**
 * Computes smooth 4-chunk seam fade parameters between vanilla Minecraft chunk render distance
 * and distant Ashfall LOD geometry.
 */
public final class SeamFadeController {

    private int seamFadeChunks;

    public SeamFadeController(int seamFadeChunks) {
        this.seamFadeChunks = Math.clamp(seamFadeChunks, 1, 16);
    }

    public void setSeamFadeChunks(int seamFadeChunks) {
        this.seamFadeChunks = Math.clamp(seamFadeChunks, 1, 16);
    }

    public int seamFadeChunks() {
        return seamFadeChunks;
    }

    /**
     * Produces {@code uCam.seamFadeParams} uniform vec4:
     * {@code (vanillaRadiusBlocks, fadeWidthBlocks, lodMaxDistBlocks, ditherPhase)}.
     */
    public float[] computeUniformVec4(int vanillaRenderDistanceChunks, int lodRenderDistanceChunks, long frameIndex) {
        float vanillaRadiusBlocks = Math.max(32.0f, vanillaRenderDistanceChunks * 16.0f);
        float fadeWidthBlocks = Math.min(vanillaRadiusBlocks * 0.5f, seamFadeChunks * 16.0f);
        float lodMaxDistBlocks = Math.max(vanillaRadiusBlocks + 128.0f, lodRenderDistanceChunks * 16.0f);
        float ditherPhase = (frameIndex & 15L) / 16.0f;
        return new float[] { vanillaRadiusBlocks, fadeWidthBlocks, lodMaxDistBlocks, ditherPhase };
    }
}
