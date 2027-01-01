package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DlssInputsTest {

    private static final float FOV = (float) Math.toRadians(70.0);

    private static Matrix4f projection() {
        return new Matrix4f().setPerspective(FOV, 1920f / 1080f, 1000f, 0.05f, true); // reversed depth
    }

    private static MemorySegment constants(Arena arena, Matrix4f curr, Matrix4f prev) {
        UpscaleFrameInputs in = new UpscaleFrameInputs(1L, null, null, null, null, null, null,
                1280, 720, 1920, 1080, 0.25f, -0.125f, 1280f, 720f, 16f, 1f, 0.05f, 1000f, FOV,
                true, false, true, false, 0f,
                projection().get(new float[16]), curr.get(new float[16]), curr.invert(new Matrix4f()).get(new float[16]), prev.get(new float[16]),
                null, null, null, null, 7L);
        MemorySegment seg = arena.allocate(StreamlineAbiLayouts.SL_CONSTANTS);
        DlssVulkanUpscaler.populateConstants(seg, in);
        return seg;
    }

    /** Multiplies the way Streamline does: row vector times row-major matrix, then divides by w. */
    private static Vector4f slTransform(MemorySegment seg, long offset, Vector4f v) {
        float[] in = {v.x, v.y, v.z, v.w};
        float[] out = new float[4];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                out[col] += in[row] * seg.get(ValueLayout.JAVA_FLOAT, offset + (row * 4L + col) * 4L);
            }
        }
        return new Vector4f(out[0], out[1], out[2], out[3]).div(out[3]);
    }

    private static void assertClose(Vector4f expected, Vector4f actual) {
        assertTrue(expected.equals(actual, 1e-3f), expected + " != " + actual);
    }

    @Test
    void matricesMapPointsTheWayStreamlineReadsThem() {
        Matrix4f currView = new Matrix4f().rotateY(0.10f).translate(1f, -2f, 3f);
        Matrix4f prevView = new Matrix4f().rotateY(0.05f).translate(1.2f, -2f, 3.1f);
        Vector4f world = new Vector4f(0.5f, 1f, -10f, 1f);
        Vector4f viewPoint = currView.transform(new Vector4f(world));
        Vector4f currClip = projection().transform(new Vector4f(viewPoint));
        currClip.div(currClip.w);
        Vector4f prevClip = projection().mul(prevView).transform(new Vector4f(world));
        prevClip.div(prevClip.w);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment seg = constants(arena, projection().mul(currView), projection().mul(prevView));
            assertClose(currClip, slTransform(seg, 32L, viewPoint));   // cameraViewToClip
            assertClose(viewPoint, slTransform(seg, 96L, currClip));   // clipToCameraView
            assertClose(currClip, slTransform(seg, 160L, currClip));   // clipToLensClip
            assertClose(prevClip, slTransform(seg, 224L, currClip));   // clipToPrevClip
            assertClose(currClip, slTransform(seg, 288L, prevClip));   // prevClipToClip
        }
    }

    @Test
    void motionIsAFractionOfTheFrameAndJitterStaysInPixels() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment seg = constants(arena, projection(), projection());
            assertEquals(0.25f, seg.get(ValueLayout.JAVA_FLOAT, 352L));
            assertEquals(-0.125f, seg.get(ValueLayout.JAVA_FLOAT, 356L));
            assertEquals(1f, seg.get(ValueLayout.JAVA_FLOAT, 360L));
            assertEquals(1f, seg.get(ValueLayout.JAVA_FLOAT, 364L));
            assertEquals(1, seg.get(ValueLayout.JAVA_BYTE, 444L)); // depthInverted
            assertEquals(1, seg.get(ValueLayout.JAVA_BYTE, 447L)); // reset
        }
    }

    @Test
    void optionsFollowTheFramesColourRange() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment opts = arena.allocate(StreamlineAbiLayouts.SL_DLSS_OPTIONS);
            DlssVulkanUpscaler.populateOptions(opts, UpscaleQuality.NATIVE_AA, 1920, 1080, false);
            assertEquals(UpscaleQuality.NATIVE_AA.slDlssMode(), opts.get(ValueLayout.JAVA_INT, 32L));
            assertEquals(1920, opts.get(ValueLayout.JAVA_INT, 36L));
            assertEquals(0, opts.get(ValueLayout.JAVA_BYTE, 56L));
            DlssVulkanUpscaler.populateOptions(opts, UpscaleQuality.QUALITY, 1920, 1080, true);
            assertEquals(1, opts.get(ValueLayout.JAVA_BYTE, 56L));
        }
    }

    @Test
    void oldBufferAddressExtensionIsSwappedForTheKhrOne() {
        assertEquals(List.of("VK_NVX_binary_import", "VK_KHR_buffer_device_address"),
                StreamlineVulkanBootstrap.resolveDeviceExtensions(List.of(
                        "VK_NVX_binary_import", "VK_EXT_buffer_device_address", "VK_KHR_buffer_device_address")));
    }

    @Test
    void featureNamesExistInBlaze3dsVulkan12Struct() {
        FeatureSet set = StreamlineFeatureSet.create(List.of("VK_NVX_binary_import"),
                List.of("timelineSemaphore", "descriptorIndexing", "bufferDeviceAddress"));
        assertEquals(3, set.features().size());
        assertThrows(RuntimeException.class, () -> StreamlineFeatureSet.create(List.of(), List.of("noSuchFeature")));
    }

    @Test
    void missingNvidiaFilesAreNamed(@TempDir Path dir) throws Exception {
        assertNull(StreamlineNatives.locateIn(List.of(dir)).interposer());
        Files.createFile(dir.resolve("sl.interposer.dll"));
        Files.createFile(dir.resolve("sl.common.dll"));
        StreamlineNatives.Lookup partial = StreamlineNatives.locateIn(List.of(dir));
        assertNull(partial.interposer());
        assertTrue(partial.problem().endsWith("sl.dlss.dll, nvngx_dlss.dll"), partial.problem());
        Files.createFile(dir.resolve("sl.dlss.dll"));
        Files.createFile(dir.resolve("nvngx_dlss.dll"));
        assertEquals(dir.resolve("sl.interposer.dll").toAbsolutePath(), StreamlineNatives.locateIn(List.of(dir)).interposer());
        assertFalse(StreamlineNatives.isSupportedPlatform("Linux", "amd64"));
        assertTrue(StreamlineNatives.isSupportedPlatform("Windows 11", "amd64"));
    }

    @Test
    void dlssStaysOffWithoutStreamlineOrOnOtherCards() {
        StreamlineVulkanBootstrap bootstrap = new StreamlineVulkanBootstrap();
        assertFalse(bootstrap.initializeEarly(List.of()));
        assertFalse(bootstrap.ownsPresent());
        assertFalse(bootstrap.status().isBlank());
        DlssVulkanUpscaler dlss = new DlssVulkanUpscaler(bootstrap);
        VulkanDeviceHandles amd = new VulkanDeviceHandles(1, 1, 1, 1, 0, 0, 1, 0, 0, 1,
                VulkanDeviceHandles.VENDOR_AMD, 0, "RX 9070 XT", false);
        VulkanDeviceHandles nvidia = new VulkanDeviceHandles(1, 1, 1, 1, 0, 0, 1, 0, 0, 1,
                VulkanDeviceHandles.VENDOR_NVIDIA, 0, "RTX", false);
        bootstrap.onDeviceFeaturesChosen(VulkanDeviceHandles.VENDOR_NVIDIA, false);
        assertTrue(bootstrap.status().contains("DLSS"), bootstrap.status()); // still names what was missing
        bootstrap.onDeviceFeaturesChosen(VulkanDeviceHandles.VENDOR_AMD, false);
        assertEquals("it needs an NVIDIA RTX graphics card", bootstrap.status());
        assertFalse(dlss.probe(amd).supported());
        assertFalse(dlss.probe(nvidia).supported());
        dlss.close();
    }
}
