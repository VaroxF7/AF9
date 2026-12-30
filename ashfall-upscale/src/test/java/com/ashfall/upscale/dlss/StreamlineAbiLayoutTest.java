package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies exact x86_64 C++ ABI byte sizes, field offsets, GUID headers, and Vulkan extension
 * filtering for NVIDIA Streamline SDK 2.14.x ({@code sl_struct.h}, {@code sl_core_types.h},
 * {@code sl_consts.h}, {@code sl_helpers_vk.h}, {@code sl_dlss.h}).
 */
class StreamlineAbiLayoutTest {

    @Test
    void verifySlVulkanInfoLayoutAndOffsets() {
        assertEquals(16L, StreamlineAbiLayouts.SL_STRUCT_TYPE.byteSize());
        assertEquals(32L, StreamlineAbiLayouts.SL_BASE_STRUCTURE.byteSize());
        assertEquals(0L, StreamlineAbiLayouts.SL_BASE_STRUCTURE.byteOffset(PathElement.groupElement("next")));
        assertEquals(8L, StreamlineAbiLayouts.SL_BASE_STRUCTURE.byteOffset(PathElement.groupElement("structType")));
        assertEquals(24L, StreamlineAbiLayouts.SL_BASE_STRUCTURE.byteOffset(PathElement.groupElement("structVersion")));

        // sl::VulkanInfo v3 (sl_helpers_vk.h): 96 bytes, align 8
        assertEquals(96L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteSize());
        assertEquals(8L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteAlignment());
        assertEquals(32L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("device")));
        assertEquals(40L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("instance")));
        assertEquals(48L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("physicalDevice")));
        assertEquals(56L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("computeQueueIndex")));
        assertEquals(60L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("computeQueueFamily")));
        assertEquals(64L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("graphicsQueueIndex")));
        assertEquals(68L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("graphicsQueueFamily")));
        assertEquals(72L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("opticalFlowQueueIndex")));
        assertEquals(76L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("opticalFlowQueueFamily")));
        assertEquals(80L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("useNativeOpticalFlowMode")));
        assertEquals(84L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("computeQueueCreateFlags")));
        assertEquals(88L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("graphicsQueueCreateFlags")));
        assertEquals(92L, StreamlineAbiLayouts.SL_VULKAN_INFO.byteOffset(PathElement.groupElement("opticalFlowQueueCreateFlags")));
    }

    @Test
    void verifyCoreAndDlssStructLayouts() {
        assertEquals(144L, StreamlineAbiLayouts.SL_PREFERENCES.byteSize());
        assertEquals(32L, StreamlineAbiLayouts.SL_PREFERENCES.byteOffset(PathElement.groupElement("showConsole")));
        assertEquals(36L, StreamlineAbiLayouts.SL_PREFERENCES.byteOffset(PathElement.groupElement("logLevel")));
        assertEquals(88L, StreamlineAbiLayouts.SL_PREFERENCES.byteOffset(PathElement.groupElement("flags")));
        assertEquals(96L, StreamlineAbiLayouts.SL_PREFERENCES.byteOffset(PathElement.groupElement("featuresToLoad")));
        assertEquals(136L, StreamlineAbiLayouts.SL_PREFERENCES.byteOffset(PathElement.groupElement("renderAPI")));

        assertEquals(184L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteSize());
        assertEquals(104L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkNumComputeQueuesRequired")));
        assertEquals(112L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkNumDeviceExtensions")));
        assertEquals(120L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkDeviceExtensions")));
        assertEquals(128L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkNumInstanceExtensions")));
        assertEquals(136L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkInstanceExtensions")));
        assertEquals(176L, StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS.byteOffset(PathElement.groupElement("vkNumOpticalFlowQueuesRequired")));

        assertEquals(56L, StreamlineAbiLayouts.SL_ADAPTER_INFO.byteSize());
        assertEquals(48L, StreamlineAbiLayouts.SL_ADAPTER_INFO.byteOffset(PathElement.groupElement("vkPhysicalDevice")));

        assertEquals(40L, StreamlineAbiLayouts.SL_VIEWPORT_HANDLE.byteSize());
        assertEquals(112L, StreamlineAbiLayouts.SL_RESOURCE.byteSize());
        assertEquals(40L, StreamlineAbiLayouts.SL_RESOURCE.byteOffset(PathElement.groupElement("native")));
        assertEquals(64L, StreamlineAbiLayouts.SL_RESOURCE.byteOffset(PathElement.groupElement("state")));
        assertEquals(88L, StreamlineAbiLayouts.SL_RESOURCE.byteOffset(PathElement.groupElement("gpuVirtualAddress")));

        assertEquals(64L, StreamlineAbiLayouts.SL_RESOURCE_TAG.byteSize());
        assertEquals(48L, StreamlineAbiLayouts.SL_RESOURCE_TAG.byteOffset(PathElement.groupElement("extent")));

        assertEquals(88L, StreamlineAbiLayouts.SL_DLSS_OPTIONS.byteSize());
        assertEquals(32L, StreamlineAbiLayouts.SL_DLSS_OPTIONS.byteOffset(PathElement.groupElement("mode")));
        assertEquals(60L, StreamlineAbiLayouts.SL_DLSS_OPTIONS.byteOffset(PathElement.groupElement("dlaaPreset")));
        assertEquals(84L, StreamlineAbiLayouts.SL_DLSS_OPTIONS.byteOffset(PathElement.groupElement("useAutoExposure")));

        assertEquals(456L, StreamlineAbiLayouts.SL_CONSTANTS.byteSize());
        assertEquals(352L, StreamlineAbiLayouts.SL_CONSTANTS.byteOffset(PathElement.groupElement("jitterOffset")));
        assertEquals(444L, StreamlineAbiLayouts.SL_CONSTANTS.byteOffset(PathElement.groupElement("depthInverted")));
        assertEquals(452L, StreamlineAbiLayouts.SL_CONSTANTS.byteOffset(PathElement.groupElement("minRelativeLinearDepthObjectSeparation")));
    }

    @Test
    void verifyGuidHeaderAndRowMajorTranspose() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment info = arena.allocate(StreamlineAbiLayouts.SL_VULKAN_INFO);
            StreamlineAbiLayouts.writeBaseHeader(
                    info, StreamlineAbiLayouts.GUID_VULKAN_INFO,
                    StreamlineAbiLayouts.K_STRUCT_VERSION_3, MemorySegment.NULL);
            assertEquals(0x0EED6FD5, info.get(ValueLayout.JAVA_INT, 8L));
            assertEquals((short) 0x82CD, info.get(ValueLayout.JAVA_SHORT, 12L));
            assertEquals((short) 0x43A9, info.get(ValueLayout.JAVA_SHORT, 14L));
            assertEquals(3L, info.get(ValueLayout.JAVA_LONG, 24L));

            // Column-major matrix with m[col=2, row=0] = 5.0f -> row-major row=0, col=2 (index 2)
            float[] colMajor = new float[16];
            colMajor[8] = 5.0f;  // col 2, row 0
            colMajor[13] = 7.0f; // col 3, row 1
            MemorySegment matBuf = arena.allocate(64L, 4L);
            StreamlineAbiLayouts.writeRowMajorFromColMajor(matBuf, 0L, colMajor);
            assertEquals(5.0f, matBuf.get(ValueLayout.JAVA_FLOAT, 2L * 4L), 1e-6f);
            assertEquals(7.0f, matBuf.get(ValueLayout.JAVA_FLOAT, (1L * 4L + 3L) * 4L), 1e-6f);
        }
    }

    @Test
    void extensionFilteringAppendsOnlySupportedAndHidesOnNonNvidia() {
        List<String> base = List.of("VK_KHR_swapchain");
        List<String> requested = List.of("VK_NVX_binary_import", "VK_NVX_image_view_handle", "VK_KHR_push_descriptor");

        // All supported -> all appended
        List<String> mergedAll = StreamlineVulkanBootstrap.filterAndMerge(
                base, requested, Set.of("VK_KHR_swapchain", "VK_NVX_binary_import", "VK_NVX_image_view_handle", "VK_KHR_push_descriptor"));
        assertEquals(4, mergedAll.size());
        assertTrue(mergedAll.contains("VK_NVX_binary_import"));
        assertTrue(mergedAll.contains("VK_NVX_image_view_handle"));
        assertTrue(mergedAll.contains("VK_KHR_push_descriptor"));

        // Non-NVIDIA (AMD RX 9070 XT) lacks VK_NVX_* -> filterAndMerge never injects unsupported extensions
        List<String> mergedAmd = StreamlineVulkanBootstrap.filterAndMerge(
                base, requested, Set.of("VK_KHR_swapchain", "VK_KHR_push_descriptor"));
        assertFalse(mergedAmd.contains("VK_NVX_binary_import"));
        assertFalse(mergedAmd.contains("VK_NVX_image_view_handle"));

        // Bootstrap cleanly hides DLSS on AMD GPU
        StreamlineVulkanBootstrap bootstrap = new StreamlineVulkanBootstrap();
        List<String> amdResult = bootstrap.mergeSupportedDeviceExtensions(
                VulkanDeviceHandles.VENDOR_AMD, base, Set.of("VK_KHR_swapchain", "VK_KHR_push_descriptor"));
        assertEquals(base, amdResult);
        assertFalse(bootstrap.isDlssVisibleOnCurrentGpu());
    }
}
