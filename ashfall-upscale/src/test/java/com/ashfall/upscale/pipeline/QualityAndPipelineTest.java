package com.ashfall.upscale.pipeline;

import com.ashfall.upscale.UpscaleConfig;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class QualityAndPipelineTest {

    @Test
    void qualityPresetsScaleMathOnUltrawide5120x1440And4K() {
        assertEquals(100, UpscaleQuality.NATIVE_AA.renderScalePercent());
        assertEquals(67, UpscaleQuality.QUALITY.renderScalePercent());
        assertEquals(59, UpscaleQuality.BALANCED.renderScalePercent());
        assertEquals(50, UpscaleQuality.PERFORMANCE.renderScalePercent());
        assertEquals(33, UpscaleQuality.ULTRA_PERFORMANCE.renderScalePercent());

        // 5120x1440 ultrawide (Janne's monitor)
        var nativeRes = UpscaleQuality.NATIVE_AA.computeRenderResolution(5120, 1440);
        assertEquals(5120, nativeRes.width());
        assertEquals(1440, nativeRes.height());

        var qualityRes = UpscaleQuality.QUALITY.computeRenderResolution(5120, 1440);
        assertEquals(3412, qualityRes.width()); // 5120 / 1.5 = 3413.3 -> even-aligned 3412
        assertEquals(960, qualityRes.height());
        assertEquals(0, qualityRes.width() % 2);
        assertEquals(0, qualityRes.height() % 2);

        var perfRes = UpscaleQuality.PERFORMANCE.computeRenderResolution(3840, 2160);
        assertEquals(1920, perfRes.width());
        assertEquals(1080, perfRes.height());

        var ultraRes = UpscaleQuality.ULTRA_PERFORMANCE.computeRenderResolution(3840, 2160);
        assertEquals(1280, ultraRes.width());
        assertEquals(720, ultraRes.height());
    }

    @Test
    void resolutionSplitKeepsUiAtNativeAndCoordinatesLodDepthBridge() {
        ResolutionSplitState split = new ResolutionSplitState();
        HaltonJitter jitter = new HaltonJitter();
        LodDepthBridge bridge = new LodDepthBridge();

        AtomicReference<int[]> overrideDims = new AtomicReference<>();
        AtomicBoolean jitterReceived = new AtomicBoolean(false);
        bridge.setDirectHook(new LodDepthBridge.DirectHook() {
            @Override
            public LodDepthBridge.LodDepthSnapshot captureFrameDepth() {
                return new LodDepthBridge.LodDepthSnapshot(
                        0x1001L, 0x1002L, 126, 5, 0x2001L, 0x2002L,
                        3412, 960, 0.05f, 16384.0f, true,
                        new float[16], new float[16], new float[16],
                        0.0f, 0.0f, 0x3001L, 42L, 1L
                );
            }

            @Override
            public void setCameraJitter(float jx, float jy, int rw, int rh) {
                jitterReceived.set(rw == 3412 && rh == 960);
            }

            @Override
            public void setRenderTargetOverride(long cImg, long cView, long dImg, long dView, int w, int h) {
                overrideDims.set(new int[]{w, h});
            }
        });

        assertTrue(split.updateDimensions(5120, 1440, UpscaleQuality.QUALITY, true));
        split.attachRenderTargets(
                new VulkanImageRef(0xA1L, 0xA2L, 0L, 97, 2, 3412, 960, 1, 1, 0, 0),
                new VulkanImageRef(0xB1L, 0xB2L, 0L, 126, 3, 3412, 960, 1, 1, 0, 0),
                new VulkanImageRef(0xC1L, 0xC2L, 0L, 97, 2, 5120, 1440, 1, 1, 0, 0)
        );

        jitter.advanceFrame(3412, 5120, true);
        split.beginWorldPass(jitter, bridge);
        assertEquals(3412, split.activeViewportWidth());
        assertEquals(960, split.activeViewportHeight());
        assertTrue(jitter.isWorldCameraPassActive());
        assertTrue(jitterReceived.get());
        assertArrayEquals(new int[]{3412, 960}, overrideDims.get());

        // Transition to native UI (GuiGraphicsExtractor)
        split.beginUpscalePass(jitter);
        assertFalse(jitter.isWorldCameraPassActive());
        split.beginNativeUiPass(jitter, false);
        assertEquals(5120, split.activeViewportWidth());
        assertEquals(1440, split.activeViewportHeight());
        assertEquals(0.0f, jitter.activeJitterX());
        assertEquals(0.0f, jitter.activeJitterY());
    }

    @Test
    void entityVelocityTrackerComputesVelocityRejectsTeleportsAndPacksStd430() {
        EntityVelocityTracker tracker = new EntityVelocityTracker();

        tracker.beginFrame(1L);
        tracker.recordEntity(10, 100.0, 64.0, 200.0, 99.5f, 64.0f, 199.5f, 100.5f, 66.0f, 200.5f);
        tracker.recordEntity(20, 0.0, 70.0, 0.0, -0.5f, 70.0f, -0.5f, 0.5f, 72.0f, 0.5f);
        // Frame 1 has zero previous displacement
        assertTrue(tracker.collectMovingEntities().isEmpty());

        tracker.beginFrame(2L);
        // Entity 10 moved +1.5 on X -> deltaToPrev = prev - curr = -1.5
        tracker.recordEntity(10, 101.5, 64.0, 200.0, 101.0f, 64.0f, 199.5f, 102.0f, 66.0f, 200.5f);
        // Entity 20 teleported 200 blocks -> must be rejected
        tracker.recordEntity(20, 200.0, 70.0, 0.0, 199.5f, 70.0f, -0.5f, 200.5f, 72.0f, 0.5f);

        List<EntityVelocityTracker.EntityMotion> moving = tracker.collectMovingEntities();
        assertEquals(1, moving.size());
        assertEquals(10, moving.getFirst().entityId());
        assertEquals(-1.5f, moving.getFirst().deltaToPrevX(), 1e-5f);

        ByteBuffer ssbo = tracker.packStd430Buffer(null);
        assertEquals(EntityVelocityTracker.HEADER_BYTES + EntityVelocityTracker.ENTRY_BYTES, ssbo.remaining());
        assertEquals(1, ssbo.getInt(0)); // entityCount
        assertEquals(10, ssbo.getInt(16 + 12)); // entityId in boundsMinAndId.w
        assertEquals(-1.5f, ssbo.getFloat(16 + 32), 1e-5f); // velocityWorld.x

        // Stale pruning
        tracker.beginFrame(10L);
        assertEquals(2, tracker.pruneStale(3L));
        assertEquals(0, tracker.trackedCount());
    }

    @Test
    void upscalerManagerSelectsFallbackWhenNativeLibsAbsentAndHidesDlssOnAmd() {
        UpscaleConfig.setBackendPreference(UpscaleConfig.BackendPreference.AUTO);
        UpscaleConfig.setQualityPreset(UpscaleQuality.QUALITY);

        try (UpscalerManager manager = new UpscalerManager(List.of())) {
            VulkanDeviceHandles rx9070xt = new VulkanDeviceHandles(
                    0x10L, 0x20L, 0x30L, 0x40L, 0, 0, 0x50L, 1, 0, 0x60L,
                    VulkanDeviceHandles.VENDOR_AMD, 0x7550, "AMD Radeon RX 9070 XT", false
            );
            manager.onVulkanDeviceCreated(rx9070xt, null);
            manager.onWindowResize(5120, 1440);

            assertFalse(manager.isDlssVisible(), "DLSS must be hidden on AMD RX 9070 XT");
            assertTrue(manager.isFallbackSupported(), "Pure Vulkan SPIR-V fallback must always be supported");
            assertEquals(UpscaleBackendType.PURE_VULKAN_FALLBACK, manager.activeBackendType());
            assertEquals(3412, manager.splitState().renderWidth());
            assertEquals(960, manager.splitState().renderHeight());
            assertEquals(5120, manager.splitState().displayWidth());
            assertEquals(1440, manager.splitState().displayHeight());

            UpscalerManager.DiagnosticsSnapshot snap = manager.diagnosticsSnapshot();
            String summary = snap.formatSummaryLine();
            assertTrue(summary.contains("3412x960 -> 5120x1440"));
            assertTrue(summary.contains("67%"));
        }
    }

    @Test
    void backendCycleHidesDlssWhenUnsupported() {
        UpscaleConfig.BackendPreference cur = UpscaleConfig.BackendPreference.AUTO;
        for (int i = 0; i < 10; i++) {
            cur = cur.next(false);
            assertNotEquals(UpscaleConfig.BackendPreference.DLSS, cur, "DLSS must be skipped when dlssVisible=false");
        }
        assertEquals(UpscaleConfig.BackendPreference.DLSS, UpscaleConfig.BackendPreference.FSR.next(true));
    }

    // --- Mock matching ashfall-lod's Optional-returning LodDepthProviderRegistry contract ---
    public record MockDepthSnapshot(
            long fusedDepthVkImage,
            long fusedDepthVkImageView,
            int depthVkFormat,
            int depthVkImageLayout,
            long lodReactiveMaskVkImage,
            long lodReactiveMaskVkImageView,
            int width,
            int height,
            float nearPlane,
            float farPlane,
            boolean reverseZ,
            float[] currViewProj,
            float[] currInvViewProj,
            float[] prevViewProj,
            float jitterOffsetX,
            float jitterOffsetY,
            long renderCompleteTimelineSemaphore,
            long renderCompleteTimelineValue,
            long frameIndex
    ) {}

    public interface MockLodDepthProvider {
        MockDepthSnapshot captureFrameDepth();
        void setCameraJitter(float jitterPixelsX, float jitterPixelsY, int renderWidth, int renderHeight);
        void setRenderTargetOverride(long cImg, long cView, long dImg, long dView, int w, int h);
    }

    public static final class MockLodDepthProviderRegistry {
        static MockLodDepthProvider active;

        public static java.util.Optional<MockLodDepthProvider> get() {
            return java.util.Optional.ofNullable(active);
        }
    }

    @Test
    void lodDepthBridgeDiscoversOptionalReturningRegistryViaMethodHandles() {
        float[] capturedJitter = new float[2];
        int[] capturedOverride = new int[2];
        MockLodDepthProviderRegistry.active = new MockLodDepthProvider() {
            @Override
            public MockDepthSnapshot captureFrameDepth() {
                return new MockDepthSnapshot(
                        0xD001L, 0xD002L, 126, 5, 0xE001L, 0xE002L,
                        3412, 960, 0.05f, 16384.0f, true,
                        new float[16], new float[16], new float[16],
                        0.125f, -0.25f, 0xF001L, 77L, 99L
                );
            }

            @Override
            public void setCameraJitter(float jx, float jy, int rw, int rh) {
                capturedJitter[0] = jx;
                capturedJitter[1] = jy;
            }

            @Override
            public void setRenderTargetOverride(long cImg, long cView, long dImg, long dView, int w, int h) {
                capturedOverride[0] = w;
                capturedOverride[1] = h;
            }
        };

        try {
            LodDepthBridge bridge = new LodDepthBridge(
                    MockLodDepthProviderRegistry.class.getName(),
                    MockLodDepthProvider.class.getName()
            );
            assertTrue(bridge.isAvailable(), "Bridge must discover Optional-returning registry");

            var optSnap = bridge.captureFrameDepth();
            assertTrue(optSnap.isPresent());
            var snap = optSnap.get();
            assertEquals(0xD001L, snap.fusedDepthVkImage());
            assertEquals(0xE001L, snap.lodReactiveMaskVkImage());
            assertEquals(3412, snap.width());
            assertEquals(960, snap.height());
            assertTrue(snap.reverseZ());
            assertEquals(77L, snap.renderCompleteTimelineValue());
            assertEquals(99L, snap.frameIndex());

            bridge.setCameraJitter(0.25f, -0.125f, 3412, 960);
            assertEquals(0.25f, capturedJitter[0], 1e-6f);
            assertEquals(-0.125f, capturedJitter[1], 1e-6f);

            bridge.setRenderTargetOverride(0x1L, 0x2L, 0x3L, 0x4L, 3412, 960);
            assertArrayEquals(new int[]{3412, 960}, capturedOverride);

            bridge.clearRenderTargetOverride();
            assertArrayEquals(new int[]{0, 0}, capturedOverride);

            // Empty Optional cleanly reports unavailable
            MockLodDepthProviderRegistry.active = null;
            assertFalse(bridge.isAvailable());
            assertTrue(bridge.captureFrameDepth().isEmpty());
        } finally {
            MockLodDepthProviderRegistry.active = null;
        }
    }
}
