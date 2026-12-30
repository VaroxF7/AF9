package com.ashfall.lod.vk;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.api.LodDepthProvider;
import com.ashfall.lod.api.LodDepthProviderRegistry;
import com.ashfall.lod.client.LodRenderStats;
import com.ashfall.lod.core.Meshlet;

import java.io.IOException;
import java.util.List;

/**
 * Top-level client-only Vulkan 1.2+ LOD rendering coordinator.
 *
 * <p>Selects the optimal backend tier ({@link VkMeshShaderBackend}, {@link VkVisibilityBufferBackend},
 * or {@link VkIndirectMultiDrawBackend}), manages the VMA 256-quad arena + timeline-semaphore
 * staging ring, coordinates Hi-Z pyramid, ray-marched clouds, Sodium visible-section mask,
 * Iris Vulkan G-buffer compat, and exposes {@link LodDepthProvider} to {@code ashfall-upscale}.
 */
public final class VulkanLodEngine implements AutoCloseable {

    private final LodConfig config;
    private final Blaze3DVulkanBridge bridge;
    private final ShaderCompiler shaderCompiler;
    private final VmaQuadArena quadArena;
    private final TimelineStagingRing stagingRing;
    private final LodRendererBackend activeBackend;
    private final HiZPyramidPass hiZPass = new HiZPyramidPass();
    private final LodCloudPass cloudPass = new LodCloudPass();
    private final SeamFadeController seamFadeController;
    private final SodiumCompatBridge sodiumBridge;
    private final IrisCompatBridge irisBridge;
    private final LodDepthProviderImpl depthProvider = new LodDepthProviderImpl();

    private long frameCounter = 0L;
    private double lastGpuFrameMs = 0.0;

    public VulkanLodEngine(
            LodConfig config,
            Blaze3DVulkanBridge bridge,
            VmaQuadArena quadArena,
            TimelineStagingRing stagingRing
    ) throws IOException {
        this.config = config;
        this.bridge = bridge;
        this.quadArena = quadArena;
        this.stagingRing = stagingRing;
        this.shaderCompiler = new ShaderCompiler();
        this.seamFadeController = new SeamFadeController(config.getSeamFadeChunks());
        this.sodiumBridge = new SodiumCompatBridge();
        this.irisBridge = new IrisCompatBridge();

        VulkanBackendTier selectedTier = VulkanBackendTier.select(
                bridge.capabilities(), config.getBackendPreference());
        this.activeBackend = switch (selectedTier) {
            case MESH_SHADER -> new VkMeshShaderBackend(config.isForceWave32OnRdna4());
            case VISIBILITY_BUFFER -> new VkVisibilityBufferBackend();
            case INDIRECT_MULTIDRAW -> new VkIndirectMultiDrawBackend();
        };

        this.activeBackend.initialize(bridge, shaderCompiler);
        this.hiZPass.initialize(bridge.capabilities(), shaderCompiler);
        this.cloudPass.initialize(shaderCompiler);
        LodDepthProviderRegistry.register(depthProvider);
    }

    public VulkanBackendTier activeTier() {
        return activeBackend.tier();
    }

    public LodRendererBackend activeBackend() {
        return activeBackend;
    }

    public LodDepthProviderImpl depthProvider() {
        return depthProvider;
    }

    public SodiumCompatBridge sodiumBridge() {
        return sodiumBridge;
    }

    public IrisCompatBridge irisBridge() {
        return irisBridge;
    }

    public SeamFadeController seamFadeController() {
        return seamFadeController;
    }

    public void uploadSection(long sectionKey, List<Meshlet> meshlets) {
        activeBackend.uploadSectionMeshlets(sectionKey, meshlets, quadArena, stagingRing);
    }

    public void evictSection(long sectionKey) {
        activeBackend.evictSection(sectionKey, quadArena);
    }

    public void renderFrame(
            float[] unjitteredViewProj,
            float[] unjitteredInvViewProj,
            float[] prevUnjitteredViewProj,
            float cameraX,
            float cameraY,
            float cameraZ,
            float elapsedSeconds,
            int vanillaRenderDistanceChunks
    ) {
        long startNanos = System.nanoTime();
        stagingRing.reclaimCompleted();

        long colorImg = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideColorImage() : bridge.activeColorVkImage();
        long colorView = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideColorImageView() : bridge.activeColorVkImageView();
        long depthImg = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideDepthImage() : bridge.activeDepthVkImage();
        long depthView = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideDepthImageView() : bridge.activeDepthVkImageView();
        int width = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideWidth() : Math.max(1, bridge.swapchainWidth());
        int height = depthProvider.hasRenderTargetOverride()
                ? depthProvider.overrideHeight() : Math.max(1, bridge.swapchainHeight());

        hiZPass.resize(width, height);
        activeBackend.onResize(width, height);

        float[] seamVec = seamFadeController.computeUniformVec4(
                vanillaRenderDistanceChunks, config.getLodRenderDistanceChunks(), frameCounter);

        LodRendererBackend.FrameContext ctx = new LodRendererBackend.FrameContext(
                bridge.activeVkCommandBuffer(),
                colorImg, colorView,
                depthImg, depthView,
                0L, 0L,
                width, height,
                unjitteredViewProj, unjitteredInvViewProj, prevUnjitteredViewProj,
                cameraX, cameraY, cameraZ,
                elapsedSeconds,
                seamVec[0], seamVec[1],
                sodiumBridge.isSodiumDetected(),
                irisBridge.isShaderPackActive(),
                config.isEnableLodClouds(),
                frameCounter
        );

        activeBackend.renderFrame(ctx);

        // Publish fused Vanilla + LOD Reverse-Z depth snapshot to ashfall-upscale
        depthProvider.publishFrameSnapshot(new LodDepthProvider.DepthSnapshot(
                depthImg,
                depthView,
                LodDepthProvider.VK_FORMAT_D32_SFLOAT,
                LodDepthProvider.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                0L, 0L,
                width, height,
                0.05f, seamVec[2],
                true,
                unjitteredViewProj,
                unjitteredInvViewProj,
                prevUnjitteredViewProj,
                depthProvider.jitterPixelsX(),
                depthProvider.jitterPixelsY(),
                stagingRing.timelineSemaphoreHandle(),
                stagingRing.latestSubmittedTimeline(),
                frameCounter
        ));

        frameCounter++;
        lastGpuFrameMs = (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    public LodRenderStats stats(int loadedSections, String syncMode) {
        return new LodRenderStats(
                activeBackend.tier().name(),
                activeBackend.isWave32Forced(),
                loadedSections,
                activeBackend.activeMeshletCount(),
                activeBackend.activeQuadCount(),
                quadArena.usedBytes(),
                quadArena.capacityBytes(),
                lastGpuFrameMs,
                syncMode
        );
    }

    @Override
    public void close() {
        LodDepthProviderRegistry.unregister(depthProvider);
        depthProvider.reset();
        activeBackend.close();
        quadArena.close();
        shaderCompiler.close();
    }
}
