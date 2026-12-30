package com.ashfall.lod;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.api.LodDepthProvider;
import com.ashfall.lod.api.LodDepthProviderRegistry;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.ParallelGreedyMesher;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.vk.Blaze3DVulkanBridge;
import com.ashfall.lod.vk.IrisCompatBridge;
import com.ashfall.lod.vk.LodDepthProviderImpl;
import com.ashfall.lod.vk.SeamFadeController;
import com.ashfall.lod.vk.ShaderCompiler;
import com.ashfall.lod.vk.SodiumCompatBridge;
import com.ashfall.lod.vk.TimelineStagingRing;
import com.ashfall.lod.vk.VkMeshShaderBackend;
import com.ashfall.lod.vk.VkVisibilityBufferBackend;
import com.ashfall.lod.vk.VmaQuadArena;
import com.ashfall.lod.vk.VulkanBackendTier;
import com.ashfall.lod.vk.VulkanCapabilities;
import com.ashfall.lod.vk.VulkanLodEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class VulkanAndSpirvShaderTest {

    static Stream<ShaderCompiler.ShaderEntry> allShaders() {
        return ShaderCompiler.ALL_SHADERS.stream();
    }

    @ParameterizedTest(name = "SPIR-V compile & validate: {0}")
    @MethodSource("allShaders")
    void everyVulkanShaderCompilesToValidSpirv15ViaLwjglShaderc(ShaderCompiler.ShaderEntry entry) throws Exception {
        try (ShaderCompiler compiler = new ShaderCompiler()) {
            byte[] spirv = compiler.compileResource(entry.fileName(), entry.shadercKind());
            assertNotNull(spirv);
            assertTrue(spirv.length >= 64, "SPIR-V too small for " + entry.fileName());
            assertEquals(0, spirv.length % 4, "SPIR-V must be 4-byte word aligned");

            int magic = (spirv[0] & 0xFF)
                    | ((spirv[1] & 0xFF) << 8)
                    | ((spirv[2] & 0xFF) << 16)
                    | ((spirv[3] & 0xFF) << 24);
            assertEquals(0x07230203, magic, "Invalid SPIR-V magic word for " + entry.fileName());
        }
    }

    @Test
    void backendAutoSelectionHonorsHardwareAndSystemPropertyOverride() {
        VulkanCapabilities rdna4 = VulkanCapabilities.rx9070XtProfile();
        VulkanCapabilities rtx = VulkanCapabilities.nvidiaRtxProfile();
        VulkanCapabilities molten = VulkanCapabilities.moltenVkProfile();

        // Auto-selection
        assertEquals(VulkanBackendTier.MESH_SHADER, VulkanBackendTier.select(rdna4, "auto"));
        assertEquals(VulkanBackendTier.MESH_SHADER, VulkanBackendTier.select(rtx, "auto"));
        assertEquals(VulkanBackendTier.INDIRECT_MULTIDRAW, VulkanBackendTier.select(molten, "auto"));

        // Mandatory Wave32 enforcement on AMD RDNA 4 & NVIDIA RTX
        assertTrue(rdna4.requiresForcedWave32());
        assertTrue(rtx.requiresForcedWave32());
        assertFalse(molten.requiresForcedWave32());

        // Explicit overrides (-Dashfall.lod.backend=visbuf|indirect|mesh)
        assertEquals(VulkanBackendTier.VISIBILITY_BUFFER, VulkanBackendTier.select(rdna4, "visbuf"));
        assertEquals(VulkanBackendTier.INDIRECT_MULTIDRAW, VulkanBackendTier.select(rdna4, "indirect"));
        assertEquals(VulkanBackendTier.INDIRECT_MULTIDRAW, VulkanBackendTier.select(molten, "mesh"));

        // RDNA 4 64MiB Infinity Cache footprint verification:
        // 5120x1440 * 8B = 56.25 MiB <= 64 MiB; 3840x2160 * 8B = 63.28 MiB <= 64 MiB; 7680x4320 * 8B = 253 MiB > 64 MiB
        assertTrue(VkVisibilityBufferBackend.fitsInRdna4InfinityCache(5120, 1440));
        assertTrue(VkVisibilityBufferBackend.fitsInRdna4InfinityCache(3840, 2160));
        assertFalse(VkVisibilityBufferBackend.fitsInRdna4InfinityCache(7680, 4320));
    }

    @Test
    void vmaQuadArena256QuadBlocksAndTimelineStagingRingZeroStall() {
        try (VmaQuadArena arena = new VmaQuadArena(16)) {
            assertEquals(2048, VmaQuadArena.BYTES_PER_BLOCK);
            var s1 = arena.allocateQuads(300); // needs 2 blocks (512 quads)
            assertNotNull(s1);
            assertEquals(2, s1.blockCount());
            assertEquals(0, s1.firstQuadOffset());

            var s2 = arena.allocateQuads(256); // needs 1 block
            assertNotNull(s2);
            assertEquals(2, s2.firstBlock());

            arena.free(s1);
            assertEquals(1, arena.usedBlocks());

            var s3 = arena.allocateQuads(512); // reuses freed blocks 0..1
            assertNotNull(s3);
            assertEquals(0, s3.firstBlock());
        }

        AtomicLong gpuTimeline = new AtomicLong(0L);
        TimelineStagingRing ring = new TimelineStagingRing(4096, 64, 0xCAFEBABEL, gpuTimeline::get);
        var r1 = ring.tryReserve(2048);
        var r2 = ring.tryReserve(2048);
        assertNotNull(r1);
        assertNotNull(r2);
        // Ring is full -> must return null instead of stalling with vkDeviceWaitIdle!
        assertNull(ring.tryReserve(64));

        // Advance GPU timeline semaphore -> reclaims r1 cleanly
        gpuTimeline.set(r1.signalTimelineValue());
        var r3 = ring.tryReserve(1024);
        assertNotNull(r3);
        assertEquals(0, r3.ringByteOffset());
    }

    @Test
    void vulkanEngineEndToEndAndUpscalerLodDepthProviderContract() throws Exception {
        AtomicLong gpuTimeline = new AtomicLong(0L);
        Blaze3DVulkanBridge bridge = new Blaze3DVulkanBridge(
                0L, 0L, 0L, 0L, 0, 0L, 0, VulkanCapabilities.rx9070XtProfile()
        );
        bridge.updateFrameHandles(0x1001L, 0x1002L, 0x2001L, 0x2002L, 0x3001L, 5120, 1440);

        // Verify startup device extension merge appends only supported extensions
        List<String> mergedExts = Blaze3DVulkanBridge.appendDeviceExtensions(
                List.of("VK_KHR_swapchain"),
                Set.of("VK_KHR_swapchain", "VK_EXT_mesh_shader", "VK_EXT_subgroup_size_control")
        );
        assertTrue(mergedExts.contains("VK_EXT_mesh_shader"));
        assertTrue(mergedExts.contains("VK_EXT_subgroup_size_control"));
        assertFalse(mergedExts.contains("VK_EXT_sampler_filter_minmax"));

        LodConfig cfg = LodConfig.defaults().setBackendPreference("auto").setForceWave32OnRdna4(true);
        try (VulkanLodEngine engine = new VulkanLodEngine(
                cfg, bridge, new VmaQuadArena(64), new TimelineStagingRing(65536, 64, 0x9999L, gpuTimeline::get)
        )) {
            assertEquals(VulkanBackendTier.MESH_SHADER, engine.activeTier());
            assertTrue(engine.activeBackend().isWave32Forced());
            assertTrue(engine.activeBackend() instanceof VkMeshShaderBackend);

            // Mesh a section and upload it
            LodOctree octree = new LodOctree();
            long key = SectionKey.pack(0, 0, 0, 0);
            VoxelSection sec = octree.getOrCreateSection(key);
            sec.fillBox(0, 0, 0, 31, 0, 31, PackedVoxel.packOpaque(1, 0, 0, 15));
            try (ParallelGreedyMesher mesher = new ParallelGreedyMesher(1, 32, true)) {
                var meshRes = mesher.meshSection(octree, key);
                engine.uploadSection(key, meshRes.meshlets());
            }
            assertEquals(6, engine.activeBackend().activeQuadCount());

            // Verify @upscaler LodDepthProviderRegistry contract (#9 & #10)
            LodDepthProvider provider = LodDepthProviderRegistry.get().orElseThrow();
            provider.setCameraJitter(0.25f, -0.375f, 3430, 965);
            provider.setRenderTargetOverride(0xAAAA1L, 0xAAAA2L, 0xBBBB1L, 0xBBBB2L, 3430, 965);

            float[] id = new float[] { 1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1 };
            engine.renderFrame(id, id, id, 0f, 80f, 0f, 1.5f, 16);

            assertTrue(provider.isActive());
            LodDepthProvider.DepthSnapshot snap = provider.captureFrameDepth();
            assertEquals(0xBBBB1L, snap.fusedDepthVkImage());
            assertEquals(0xBBBB2L, snap.fusedDepthVkImageView());
            assertEquals(3430, snap.width());
            assertEquals(965, snap.height());
            assertTrue(snap.reverseZ());
            assertEquals(0.25f, snap.jitterOffsetX(), 1e-6f);
            assertEquals(-0.375f, snap.jitterOffsetY(), 1e-6f);
            assertEquals(0x9999L, snap.renderCompleteTimelineSemaphore());

            // Confirm #10: all-zeros clears render target override back to Blaze3D swapchain!
            provider.setRenderTargetOverride(0L, 0L, 0L, 0L, 0, 0);
            engine.renderFrame(id, id, id, 0f, 80f, 0f, 1.6f, 16);
            LodDepthProvider.DepthSnapshot restored = provider.captureFrameDepth();
            assertEquals(0x2001L, restored.fusedDepthVkImage());
            assertEquals(5120, restored.width());
            assertEquals(1440, restored.height());

            // Verify Sodium/Iris/SeamFade helpers
            SodiumCompatBridge sodium = engine.sodiumBridge();
            sodium.markVanillaSectionVisible(-3, 5);
            assertTrue(sodium.isVanillaSectionVisible(-3, 5));
            assertFalse(sodium.isVanillaSectionVisible(-2, 5));

            IrisCompatBridge iris = new IrisCompatBridge(true);
            iris.updateIrisState(true, 1L, 2L, 3L, 4L);
            assertTrue(iris.isShaderPackActive());
            assertEquals(16384f, iris.buildUniforms(id, id, 0.05f, 16384f).dhFarPlane());

            SeamFadeController seam = new SeamFadeController(4);
            float[] seamVec = seam.computeUniformVec4(16, 512, 0L);
            assertEquals(256.0f, seamVec[0]);
            assertEquals(64.0f, seamVec[1]); // 4 chunks = 64 blocks
        }
        assertTrue(LodDepthProviderRegistry.get().isEmpty());
    }

    @Test
    void dedicatedServerPackagesHaveZeroClientOrVulkanImports() throws Exception {
        Path srcMain = Path.of("src/main/java/com/ashfall/lod");
        List<String> serverSafeDirs = List.of("api", "core", "storage", "sync");
        for (String dir : serverSafeDirs) {
            Path p = srcMain.resolve(dir);
            try (Stream<Path> files = Files.walk(p)) {
                for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                    String content = Files.readString(f);
                    assertFalse(content.contains("import org.lwjgl.vulkan"),
                            "Server-safe file must not import Vulkan: " + f);
                    assertFalse(content.contains("import com.mojang.blaze3d"),
                            "Server-safe file must not import Blaze3D: " + f);
                    assertFalse(content.contains("import net.minecraft.client"),
                            "Server-safe file must not import MC client: " + f);
                }
            }
        }
    }
}
