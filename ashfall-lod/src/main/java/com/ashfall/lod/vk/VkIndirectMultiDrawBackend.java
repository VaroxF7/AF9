package com.ashfall.lod.vk;

import com.ashfall.lod.core.Meshlet;
import com.ashfall.lod.core.PackedQuad;
import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tier 3 Universal Vulkan 1.2 / MoltenVK fallback backend using compute culling
 * ({@code indirect_cull.comp}) + {@code vkCmdDrawIndexedIndirectCount} ({@code indirect.vert} +
 * {@code mesh_shade.frag}).
 *
 * <p>Requires zero mesh-shader or visibility-buffer extensions; runs everywhere Vulkan 1.2 or
 * MoltenVK is available.
 */
public final class VkIndirectMultiDrawBackend implements LodRendererBackend {

    public static final int INDIRECT_COMMAND_STRIDE_BYTES = 20; // sizeof(VkDrawIndexedIndirectCommand)

    private final Map<Long, SectionSlot> uploadedSections = new ConcurrentHashMap<>();
    private byte[] cullSpirv;
    private byte[] vertSpirv;
    private byte[] fragSpirv;
    private int totalMeshlets;
    private int totalQuads;

    @Override
    public VulkanBackendTier tier() {
        return VulkanBackendTier.INDIRECT_MULTIDRAW;
    }

    @Override
    public boolean isWave32Forced() {
        return false;
    }

    @Override
    public void initialize(Blaze3DVulkanBridge bridge, ShaderCompiler shaderCompiler) throws IOException {
        this.cullSpirv = shaderCompiler.compileResource("indirect_cull.comp", Shaderc.shaderc_compute_shader);
        this.vertSpirv = shaderCompiler.compileResource("indirect.vert", Shaderc.shaderc_vertex_shader);
        this.fragSpirv = shaderCompiler.compileResource("mesh_shade.frag", Shaderc.shaderc_fragment_shader);
    }

    @Override
    public void onResize(int width, int height) {
        // Indirect multi-draw binds directly to Blaze3D or upscaler override color+depth attachments
    }

    @Override
    public synchronized void uploadSectionMeshlets(
            long sectionKey,
            List<Meshlet> meshlets,
            VmaQuadArena arena,
            TimelineStagingRing staging
    ) {
        evictSection(sectionKey, arena);
        if (meshlets == null || meshlets.isEmpty()) {
            return;
        }
        int sectionQuads = 0;
        for (Meshlet m : meshlets) {
            sectionQuads += m.quadCount();
        }
        VmaQuadArena.AllocationSlice slice = arena.allocateQuads(sectionQuads);
        if (slice == null) {
            return;
        }
        int bytes = sectionQuads * PackedQuad.BYTES + meshlets.size() * Meshlet.GPU_DESC_BYTES;
        TimelineStagingRing.StagingReservation res = staging.tryReserve(bytes);
        if (res == null) {
            arena.free(slice);
            return;
        }
        int quadCursor = slice.firstQuadOffset();
        for (Meshlet m : meshlets) {
            m.writeGpuDescriptor(res.view(), quadCursor, 0);
            quadCursor += m.quadCount();
        }
        for (Meshlet m : meshlets) {
            m.writeQuads(res.view());
        }
        uploadedSections.put(sectionKey, new SectionSlot(slice, meshlets.size(), sectionQuads));
        totalMeshlets += meshlets.size();
        totalQuads += sectionQuads;
    }

    @Override
    public synchronized void evictSection(long sectionKey, VmaQuadArena arena) {
        SectionSlot prev = uploadedSections.remove(sectionKey);
        if (prev != null) {
            arena.free(prev.slice());
            totalMeshlets -= prev.meshletCount();
            totalQuads -= prev.quadCount();
        }
    }

    @Override
    public void renderFrame(FrameContext ctx) {
        // Pass 1: vkCmdFillBuffer(drawCount, 0) -> indirect_cull.comp (groups = (totalMeshlets + 63)/64)
        // Pass 2: barrier -> vkCmdDrawIndexedIndirectCount(cmdBuf, indirectBuf, 0, drawCountBuf, 0, maxDrawCount, 20)
    }

    public int cullDispatchGroups() {
        return (totalMeshlets + 63) / 64;
    }

    public byte[] cullSpirv() { return cullSpirv; }
    public byte[] vertSpirv() { return vertSpirv; }
    public byte[] fragSpirv() { return fragSpirv; }

    @Override
    public int activeMeshletCount() { return totalMeshlets; }

    @Override
    public int activeQuadCount() { return totalQuads; }

    @Override
    public void close() {
        uploadedSections.clear();
        totalMeshlets = 0;
        totalQuads = 0;
    }

    private record SectionSlot(VmaQuadArena.AllocationSlice slice, int meshletCount, int quadCount) {}
}
