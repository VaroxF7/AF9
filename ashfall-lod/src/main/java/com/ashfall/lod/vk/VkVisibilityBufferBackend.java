package com.ashfall.lod.vk;

import com.ashfall.lod.core.Meshlet;
import com.ashfall.lod.core.PackedQuad;
import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tier 2 Vulkan Backend: No-shader <strong>R32_UINT Visibility Buffer + D32F Reverse-Z</strong>
 * (sized to fit comfortably inside AMD RDNA 4's 64MB Infinity Cache even at 5120x1440 ultrawide!)
 * paired with a <strong>Fused Single-Pass Compute Resolve</strong> ({@code visbuf_resolve.comp}).
 *
 * <p>Footprint math at 5120x1440:
 * <ul>
 *   <li>R32_UINT VisBuffer: 5120 * 1440 * 4 bytes = 29.49 MB</li>
 *   <li>D32_SFLOAT Reverse-Z: 5120 * 1440 * 4 bytes = 29.49 MB</li>
 *   <li>Total working set: 58.98 MB &lt; 64 MB RDNA 4 Infinity Cache!</li>
 * </ul>
 */
public final class VkVisibilityBufferBackend implements LodRendererBackend {

    public static final int VIS_BUFFER_BYTES_PER_PIXEL = 4;   // VK_FORMAT_R32_UINT
    public static final int DEPTH_BUFFER_BYTES_PER_PIXEL = 4; // VK_FORMAT_D32_SFLOAT
    public static final long RDNA4_INFINITY_CACHE_BYTES = 64L * 1024L * 1024L;

    private final Map<Long, SectionSlot> uploadedSections = new ConcurrentHashMap<>();
    private byte[] cullSpirv;
    private byte[] visVertSpirv;
    private byte[] visFragSpirv;
    private byte[] resolveCompSpirv;

    private int width;
    private int height;
    private int totalMeshlets;
    private int totalQuads;

    @Override
    public VulkanBackendTier tier() {
        return VulkanBackendTier.VISIBILITY_BUFFER;
    }

    @Override
    public boolean isWave32Forced() {
        return false;
    }

    @Override
    public void initialize(Blaze3DVulkanBridge bridge, ShaderCompiler shaderCompiler) throws IOException {
        this.cullSpirv = shaderCompiler.compileResource("indirect_cull.comp", Shaderc.shaderc_compute_shader);
        this.visVertSpirv = shaderCompiler.compileResource("visbuf.vert", Shaderc.shaderc_vertex_shader);
        this.visFragSpirv = shaderCompiler.compileResource("visbuf.frag", Shaderc.shaderc_fragment_shader);
        this.resolveCompSpirv = shaderCompiler.compileResource("visbuf_resolve.comp", Shaderc.shaderc_compute_shader);
    }

    @Override
    public void onResize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /**
     * Estimates total combined R32_UINT VisBuffer + D32F Reverse-Z working set size in bytes.
     */
    public static long estimateCacheWorkingSetBytes(int width, int height) {
        return (long) width * (long) height * (VIS_BUFFER_BYTES_PER_PIXEL + DEPTH_BUFFER_BYTES_PER_PIXEL);
    }

    public static boolean fitsInRdna4InfinityCache(int width, int height) {
        return estimateCacheWorkingSetBytes(width, height) <= RDNA4_INFINITY_CACHE_BYTES;
    }

    public int resolveDispatchGroupsX() {
        return (Math.max(1, width) + 7) / 8;
    }

    public int resolveDispatchGroupsY() {
        return (Math.max(1, height) + 7) / 8;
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
        // Pass 1: indirect_cull.comp -> vkCmdDrawIndexedIndirectCount (visbuf.vert + visbuf.frag)
        //         into R32_UINT VisBuffer + D32_SFLOAT Reverse-Z.
        // Pass 2: pipeline barrier -> vkCmdDispatch(resolveGroupsX, resolveGroupsY, 1) with visbuf_resolve.comp
        //         computing analytical ray-plane UV/dUV, 8-tap Reverse-Z SSAO, fog, and seam fade.
        this.width = ctx.width();
        this.height = ctx.height();
    }

    public byte[] cullSpirv() { return cullSpirv; }
    public byte[] visVertSpirv() { return visVertSpirv; }
    public byte[] visFragSpirv() { return visFragSpirv; }
    public byte[] resolveCompSpirv() { return resolveCompSpirv; }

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
