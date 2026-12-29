package com.ashfall.lod.vk;

import com.ashfall.lod.core.Meshlet;

import java.io.IOException;
import java.util.List;

/**
 * Common interface implemented by Ashfall's 3 auto-selected Vulkan 1.2+ LOD rendering backends:
 * <ul>
 *   <li>{@link VkMeshShaderBackend} (Tier 1: {@code VK_EXT_mesh_shader} + Wave32)</li>
 *   <li>{@link VkVisibilityBufferBackend} (Tier 2: R32_UINT VisBuffer + Fused Compute Resolve)</li>
 *   <li>{@link VkIndirectMultiDrawBackend} (Tier 3: {@code vkCmdDrawIndexedIndirectCount})</li>
 * </ul>
 */
public interface LodRendererBackend extends AutoCloseable {

    VulkanBackendTier tier();

    boolean isWave32Forced();

    void initialize(Blaze3DVulkanBridge bridge, ShaderCompiler shaderCompiler) throws IOException;

    void onResize(int width, int height);

    void uploadSectionMeshlets(long sectionKey, List<Meshlet> meshlets, VmaQuadArena arena, TimelineStagingRing staging);

    void evictSection(long sectionKey, VmaQuadArena arena);

    void renderFrame(FrameContext ctx);

    int activeMeshletCount();

    int activeQuadCount();

    @Override
    void close();

    record FrameContext(
            long vkCommandBuffer,
            long colorVkImage,
            long colorVkImageView,
            long depthVkImage,
            long depthVkImageView,
            long reactiveMaskVkImage,
            long reactiveMaskVkImageView,
            int width,
            int height,
            float[] viewProj,
            float[] invViewProj,
            float[] prevViewProj,
            float cameraX,
            float cameraY,
            float cameraZ,
            float elapsedSeconds,
            float vanillaRenderRadiusBlocks,
            float seamFadeWidthBlocks,
            boolean sodiumMaskActive,
            boolean irisShaderPackActive,
            boolean lodCloudsEnabled,
            long frameIndex
    ) {}
}
