package com.ashfall.upscale.fsr;

import org.junit.jupiter.api.Test;
import org.lwjgl.vulkan.VK10;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies exact x86_64 C ABI byte sizes and member offsets for AMD FidelityFX SDK 2.x Vulkan
 * structs ({@code ffx_api.h}, {@code ffx_api_types.h}, {@code ffx_api_vk.h}, {@code ffx_upscale.h}).
 */
class FfxAbiLayoutTest {

    @Test
    void verifyFfxCreateBackendVkDescLayoutAndOffsets() {
        assertEquals(16L, FfxAbiLayouts.FFX_API_HEADER.byteSize());
        assertEquals(8L, FfxAbiLayouts.FFX_API_HEADER.byteAlignment());
        assertEquals(0L, FfxAbiLayouts.FFX_API_HEADER.byteOffset(PathElement.groupElement("type")));
        assertEquals(8L, FfxAbiLayouts.FFX_API_HEADER.byteOffset(PathElement.groupElement("pNext")));

        assertEquals(24L, FfxAbiLayouts.VK_DEVICE_CONTEXT.byteSize());
        assertEquals(0L, FfxAbiLayouts.VK_DEVICE_CONTEXT.byteOffset(PathElement.groupElement("vkDevice")));
        assertEquals(8L, FfxAbiLayouts.VK_DEVICE_CONTEXT.byteOffset(PathElement.groupElement("vkPhysicalDevice")));
        assertEquals(16L, FfxAbiLayouts.VK_DEVICE_CONTEXT.byteOffset(PathElement.groupElement("vkDeviceProcAddr")));

        // ffxCreateBackendVKDesc: 16 (header) + 24 (VkDeviceContext) = 40 bytes
        assertEquals(40L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteSize());
        assertEquals(8L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteAlignment());
        assertEquals(0L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteOffset(PathElement.groupElement("header")));
        assertEquals(16L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteOffset(
                PathElement.groupElement("deviceContext"), PathElement.groupElement("vkDevice")));
        assertEquals(24L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteOffset(
                PathElement.groupElement("deviceContext"), PathElement.groupElement("vkPhysicalDevice")));
        assertEquals(32L, FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC.byteOffset(
                PathElement.groupElement("deviceContext"), PathElement.groupElement("vkDeviceProcAddr")));

        assertEquals(0x01000003L, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK);
        assertEquals(0x00000003L, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK_DEPRECATED);
    }

    @Test
    void verifyFfxResourceAndContextDescLayouts() {
        assertEquals(32L, FfxAbiLayouts.FFX_RESOURCE_DESCRIPTION.byteSize());
        assertEquals(48L, FfxAbiLayouts.FFX_API_RESOURCE.byteSize());
        assertEquals(8L, FfxAbiLayouts.FFX_API_RESOURCE.byteAlignment());
        assertEquals(0L, FfxAbiLayouts.FFX_API_RESOURCE.byteOffset(PathElement.groupElement("resource")));
        assertEquals(8L, FfxAbiLayouts.FFX_API_RESOURCE.byteOffset(PathElement.groupElement("description")));
        assertEquals(40L, FfxAbiLayouts.FFX_API_RESOURCE.byteOffset(PathElement.groupElement("state")));

        assertEquals(48L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE.byteSize());
        assertEquals(16L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE.byteOffset(PathElement.groupElement("flags")));
        assertEquals(20L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE.byteOffset(PathElement.groupElement("maxRenderSize")));
        assertEquals(28L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE.byteOffset(PathElement.groupElement("maxUpscaleSize")));
        assertEquals(40L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE.byteOffset(PathElement.groupElement("fpMessage")));

        assertEquals(24L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE_VERSION.byteSize());
        assertEquals(16L, FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE_VERSION.byteOffset(PathElement.groupElement("version")));
    }

    @Test
    void verifyFfxDispatchDescUpscaleAndQueryLayouts() {
        assertEquals(432L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteSize());
        assertEquals(8L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteAlignment());
        assertEquals(0L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("header")));
        assertEquals(16L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("commandList")));
        assertEquals(24L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("color")));
        assertEquals(72L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("depth")));
        assertEquals(120L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("motionVectors")));
        assertEquals(168L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("exposure")));
        assertEquals(216L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("reactive")));
        assertEquals(264L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("transparencyAndComposition")));
        assertEquals(312L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("output")));
        assertEquals(360L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("jitterOffset")));
        assertEquals(368L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("motionVectorScale")));
        assertEquals(376L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("renderSize")));
        assertEquals(384L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("upscaleSize")));
        assertEquals(392L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("enableSharpening")));
        assertEquals(396L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("sharpness")));
        assertEquals(400L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("frameTimeDelta")));
        assertEquals(404L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("preExposure")));
        assertEquals(408L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("reset")));
        assertEquals(412L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("cameraNear")));
        assertEquals(416L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("cameraFar")));
        assertEquals(420L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("cameraFovAngleVertical")));
        assertEquals(424L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("viewSpaceToMetersFactor")));
        assertEquals(428L, FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE.byteOffset(PathElement.groupElement("flags")));

        assertEquals(56L, FfxAbiLayouts.FFX_QUERY_DESC_GET_VERSIONS.byteSize());
        assertEquals(32L, FfxAbiLayouts.FFX_QUERY_GET_PROVIDER_VERSION.byteSize());
        assertEquals(24L, FfxAbiLayouts.FFX_OVERRIDE_VERSION.byteSize());
    }

    @Test
    void verifyHeaderChainingAndFormatMapping() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment backend = arena.allocate(FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC);
            MemorySegment upscale = arena.allocate(FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE);
            FfxAbiLayouts.writeHeader(backend, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK, MemorySegment.NULL);
            FfxAbiLayouts.writeHeader(upscale, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE, backend);

            assertEquals(FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE, upscale.get(ValueLayout.JAVA_LONG, 0L));
            assertEquals(backend.address(), upscale.get(ValueLayout.ADDRESS, 8L).address());
        }

        assertEquals(FfxAbiLayouts.FFX_API_SURFACE_FORMAT_R16G16B16A16_FLOAT,
                FfxAbiLayouts.vkFormatToFfxSurfaceFormat(VK10.VK_FORMAT_R16G16B16A16_SFLOAT));
        assertEquals(FfxAbiLayouts.FFX_API_SURFACE_FORMAT_R32_FLOAT,
                FfxAbiLayouts.vkFormatToFfxSurfaceFormat(VK10.VK_FORMAT_D32_SFLOAT));
        assertEquals(FfxAbiLayouts.FFX_API_SURFACE_FORMAT_R16G16_FLOAT,
                FfxAbiLayouts.vkFormatToFfxSurfaceFormat(VK10.VK_FORMAT_R16G16_SFLOAT));
        assertEquals(FfxAbiLayouts.FFX_API_SURFACE_FORMAT_R8_UNORM,
                FfxAbiLayouts.vkFormatToFfxSurfaceFormat(VK10.VK_FORMAT_R8_UNORM));

        assertTrue(FfxVulkanUpscaler.isFsr4Version("4.0.2"));
        assertTrue(FfxVulkanUpscaler.isFsr4Version("4.1.2"));
        assertTrue(FfxVulkanUpscaler.isFsr4Version("FSR 4 ML"));
        assertFalse(FfxVulkanUpscaler.isFsr4Version("3.1.4"));
    }
}
