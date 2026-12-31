package com.ashfall.upscale.fsr;

import com.ashfall.upscale.pipeline.VulkanImageRef;
import org.lwjgl.vulkan.VK10;

import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.VarHandle;

/**
 * Exact Java 25 FFM ({@code java.lang.foreign.*}) C ABI layouts and constants for
 * AMD FidelityFX SDK 2.x Vulkan ({@code ffx_api.h}, {@code ffx_api_types.h},
 * {@code ffx_api_vk.h}, {@code ffx_upscale.h} — MIT licensed).
 *
 * <p>All struct byte sizes and field offsets match the official 64-bit x86_64 C ABI.
 */
public final class FfxAbiLayouts {

    private FfxAbiLayouts() {
    }

    // --- Return codes (ffx_api.h) ---
    public static final int FFX_API_RETURN_OK = 0;
    public static final int FFX_API_RETURN_ERROR = 1;
    public static final int FFX_API_RETURN_ERROR_UNKNOWN_DESCTYPE = 2;
    public static final int FFX_API_RETURN_ERROR_RUNTIME_ERROR = 3;
    public static final int FFX_API_RETURN_NO_PROVIDER = 4;
    public static final int FFX_API_RETURN_ERROR_MEMORY = 5;
    public static final int FFX_API_RETURN_ERROR_PARAMETER = 6;
    public static final int FFX_API_RETURN_PROVIDER_NO_SUPPORT_NEW_DESCTYPE = 7;

    // --- Effect & Backend masks/IDs ---
    public static final long FFX_API_EFFECT_ID_UPSCALE = 0x00010000L;
    public static final long FFX_API_BACKEND_ID_VK = 0x01000000L;

    // --- Descriptor type constants ---
    public static final long FFX_API_QUERY_DESC_TYPE_GET_VERSIONS = 4L;
    public static final long FFX_API_DESC_TYPE_OVERRIDE_VERSION = 5L;
    public static final long FFX_API_QUERY_DESC_TYPE_GET_PROVIDER_VERSION = 6L;

    /** FidelityFX SDK 2.x Vulkan backend create desc type: {@code FFX_API_MAKE_BACKEND_SUB_ID(FFX_API_BACKEND_ID_VK, 0x03)}. */
    public static final long FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK = FFX_API_BACKEND_ID_VK | 0x03L;
    /** Deprecated FSR 3.1.4 Vulkan backend create desc type (identical binary layout). */
    public static final long FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK_DEPRECATED = 0x00000003L;

    public static final long FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE = FFX_API_EFFECT_ID_UPSCALE | 0x00L;
    public static final long FFX_API_DISPATCH_DESC_TYPE_UPSCALE = FFX_API_EFFECT_ID_UPSCALE | 0x01L;
    public static final long FFX_API_QUERY_DESC_TYPE_UPSCALE_GETJITTERPHASECOUNT = FFX_API_EFFECT_ID_UPSCALE | 0x04L;
    public static final long FFX_API_QUERY_DESC_TYPE_UPSCALE_GETJITTEROFFSET = FFX_API_EFFECT_ID_UPSCALE | 0x05L;
    public static final long FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE_VERSION = FFX_API_EFFECT_ID_UPSCALE | 0x0BL;

    // --- Upscaler version (FFX_UPSCALER_VERSION 4.1.2) ---
    public static final int FFX_UPSCALER_VERSION_MAJOR = 4;
    public static final int FFX_UPSCALER_VERSION_MINOR = 1;
    public static final int FFX_UPSCALER_VERSION_PATCH = 2;
    public static final int FFX_UPSCALER_VERSION =
            (FFX_UPSCALER_VERSION_MAJOR << 22) | (FFX_UPSCALER_VERSION_MINOR << 12) | FFX_UPSCALER_VERSION_PATCH;

    // --- FfxApiCreateContextUpscaleFlags ---
    public static final int FFX_UPSCALE_ENABLE_HIGH_DYNAMIC_RANGE = 1 << 0;
    public static final int FFX_UPSCALE_ENABLE_DISPLAY_RESOLUTION_MOTION_VECTORS = 1 << 1;
    public static final int FFX_UPSCALE_ENABLE_MOTION_VECTORS_JITTER_CANCELLATION = 1 << 2;
    public static final int FFX_UPSCALE_ENABLE_DEPTH_INVERTED = 1 << 3;
    public static final int FFX_UPSCALE_ENABLE_DEPTH_INFINITE = 1 << 4;
    public static final int FFX_UPSCALE_ENABLE_AUTO_EXPOSURE = 1 << 5;
    public static final int FFX_UPSCALE_ENABLE_DYNAMIC_RESOLUTION = 1 << 6;
    public static final int FFX_UPSCALE_ENABLE_DEBUG_CHECKING = 1 << 7;
    public static final int FFX_UPSCALE_ENABLE_NON_LINEAR_COLORSPACE = 1 << 8;

    // --- FfxApiDispatchFsrUpscaleFlags ---
    public static final int FFX_UPSCALE_FLAG_DRAW_DEBUG_VIEW = 1 << 0;
    public static final int FFX_UPSCALE_FLAG_NON_LINEAR_COLOR_SRGB = 1 << 1;

    // --- Resource types, usage, states, formats (ffx_api_types.h) ---
    public static final int FFX_API_RESOURCE_TYPE_BUFFER = 0;
    public static final int FFX_API_RESOURCE_TYPE_TEXTURE1D = 1;
    public static final int FFX_API_RESOURCE_TYPE_TEXTURE2D = 2;

    public static final int FFX_API_RESOURCE_USAGE_READ_ONLY = 0;
    public static final int FFX_API_RESOURCE_USAGE_RENDERTARGET = 1 << 0;
    public static final int FFX_API_RESOURCE_USAGE_UAV = 1 << 1;
    public static final int FFX_API_RESOURCE_USAGE_DEPTHTARGET = 1 << 2;

    public static final int FFX_API_RESOURCE_STATE_COMMON = 1 << 0;
    public static final int FFX_API_RESOURCE_STATE_UNORDERED_ACCESS = 1 << 1;
    public static final int FFX_API_RESOURCE_STATE_COMPUTE_READ = 1 << 2;
    public static final int FFX_API_RESOURCE_STATE_PIXEL_READ = 1 << 3;
    public static final int FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ =
            FFX_API_RESOURCE_STATE_PIXEL_READ | FFX_API_RESOURCE_STATE_COMPUTE_READ;
    public static final int FFX_API_RESOURCE_STATE_COPY_SRC = 1 << 4;
    public static final int FFX_API_RESOURCE_STATE_GENERIC_READ =
            FFX_API_RESOURCE_STATE_COPY_SRC | FFX_API_RESOURCE_STATE_COMPUTE_READ;
    public static final int FFX_API_RESOURCE_STATE_RENDER_TARGET = 1 << 8;
    public static final int FFX_API_RESOURCE_STATE_DEPTH_ATTACHMENT = 1 << 9;

    public static final int FFX_API_SURFACE_FORMAT_UNKNOWN = 0;
    public static final int FFX_API_SURFACE_FORMAT_R32G32B32A32_FLOAT = 3;
    public static final int FFX_API_SURFACE_FORMAT_R16G16B16A16_FLOAT = 4;
    public static final int FFX_API_SURFACE_FORMAT_R32G32_FLOAT = 6;
    public static final int FFX_API_SURFACE_FORMAT_R8G8B8A8_UNORM = 10;
    public static final int FFX_API_SURFACE_FORMAT_R8G8B8A8_SNORM = 11;
    public static final int FFX_API_SURFACE_FORMAT_R8G8B8A8_SRGB = 12;
    public static final int FFX_API_SURFACE_FORMAT_B8G8R8A8_UNORM = 14;
    public static final int FFX_API_SURFACE_FORMAT_B8G8R8A8_SRGB = 15;
    public static final int FFX_API_SURFACE_FORMAT_R11G11B10_FLOAT = 16;
    public static final int FFX_API_SURFACE_FORMAT_R10G10B10A2_UNORM = 17;
    public static final int FFX_API_SURFACE_FORMAT_R16G16_FLOAT = 18;
    public static final int FFX_API_SURFACE_FORMAT_R16_FLOAT = 21;
    public static final int FFX_API_SURFACE_FORMAT_R16_UNORM = 23;
    public static final int FFX_API_SURFACE_FORMAT_R8_UNORM = 25;
    public static final int FFX_API_SURFACE_FORMAT_R8G8_UNORM = 26;
    public static final int FFX_API_SURFACE_FORMAT_R32_FLOAT = 28;

    // =========================================================================
    // FFM StructLayouts (exact 64-bit C ABI)
    // =========================================================================

    /** {@code struct ffxApiHeader} (16 bytes, align 8). */
    public static final StructLayout FFX_API_HEADER = MemoryLayout.structLayout(
            ValueLayout.JAVA_LONG.withName("type"),
            ValueLayout.ADDRESS.withName("pNext")
    ).withName("ffxApiHeader");

    /** {@code struct VkDeviceContext} (24 bytes, align 8). */
    public static final StructLayout VK_DEVICE_CONTEXT = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("vkDevice"),
            ValueLayout.ADDRESS.withName("vkPhysicalDevice"),
            ValueLayout.ADDRESS.withName("vkDeviceProcAddr")
    ).withName("VkDeviceContext");

    /** {@code struct ffxCreateBackendVKDesc} (40 bytes, align 8). */
    public static final StructLayout FFX_CREATE_BACKEND_VK_DESC = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            VK_DEVICE_CONTEXT.withName("deviceContext")
    ).withName("ffxCreateBackendVKDesc");

    /** {@code struct FfxApiDimensions2D} (8 bytes, align 4). */
    public static final StructLayout FFX_DIMENSIONS_2D = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("width"),
            ValueLayout.JAVA_INT.withName("height")
    ).withName("FfxApiDimensions2D");

    /** {@code struct FfxApiFloatCoords2D} (8 bytes, align 4). */
    public static final StructLayout FFX_FLOAT_COORDS_2D = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("x"),
            ValueLayout.JAVA_FLOAT.withName("y")
    ).withName("FfxApiFloatCoords2D");

    /** {@code struct FfxApiResourceDescription} (32 bytes, align 4). */
    public static final StructLayout FFX_RESOURCE_DESCRIPTION = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("type"),
            ValueLayout.JAVA_INT.withName("format"),
            ValueLayout.JAVA_INT.withName("width"),
            ValueLayout.JAVA_INT.withName("height"),
            ValueLayout.JAVA_INT.withName("depth"),
            ValueLayout.JAVA_INT.withName("mipCount"),
            ValueLayout.JAVA_INT.withName("flags"),
            ValueLayout.JAVA_INT.withName("usage")
    ).withName("FfxApiResourceDescription");

    /** {@code struct FfxApiResource} (48 bytes, align 8). */
    public static final StructLayout FFX_API_RESOURCE = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("resource"),
            FFX_RESOURCE_DESCRIPTION.withName("description"),
            ValueLayout.JAVA_INT.withName("state"),
            MemoryLayout.paddingLayout(4)
    ).withName("FfxApiResource");

    /** {@code struct ffxCreateContextDescUpscale} (48 bytes, align 8). */
    public static final StructLayout FFX_CREATE_CONTEXT_DESC_UPSCALE = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.JAVA_INT.withName("flags"),
            FFX_DIMENSIONS_2D.withName("maxRenderSize"),
            FFX_DIMENSIONS_2D.withName("maxUpscaleSize"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("fpMessage")
    ).withName("ffxCreateContextDescUpscale");

    /** {@code struct ffxCreateContextDescUpscaleVersion} (24 bytes, align 8). */
    public static final StructLayout FFX_CREATE_CONTEXT_DESC_UPSCALE_VERSION = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.JAVA_INT.withName("version"),
            MemoryLayout.paddingLayout(4)
    ).withName("ffxCreateContextDescUpscaleVersion");

    /** {@code struct ffxDispatchDescUpscale} (432 bytes, align 8). */
    public static final StructLayout FFX_DISPATCH_DESC_UPSCALE = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.ADDRESS.withName("commandList"),
            FFX_API_RESOURCE.withName("color"),
            FFX_API_RESOURCE.withName("depth"),
            FFX_API_RESOURCE.withName("motionVectors"),
            FFX_API_RESOURCE.withName("exposure"),
            FFX_API_RESOURCE.withName("reactive"),
            FFX_API_RESOURCE.withName("transparencyAndComposition"),
            FFX_API_RESOURCE.withName("output"),
            FFX_FLOAT_COORDS_2D.withName("jitterOffset"),
            FFX_FLOAT_COORDS_2D.withName("motionVectorScale"),
            FFX_DIMENSIONS_2D.withName("renderSize"),
            FFX_DIMENSIONS_2D.withName("upscaleSize"),
            ValueLayout.JAVA_BOOLEAN.withName("enableSharpening"),
            MemoryLayout.paddingLayout(3),
            ValueLayout.JAVA_FLOAT.withName("sharpness"),
            ValueLayout.JAVA_FLOAT.withName("frameTimeDelta"),
            ValueLayout.JAVA_FLOAT.withName("preExposure"),
            ValueLayout.JAVA_BOOLEAN.withName("reset"),
            MemoryLayout.paddingLayout(3),
            ValueLayout.JAVA_FLOAT.withName("cameraNear"),
            ValueLayout.JAVA_FLOAT.withName("cameraFar"),
            ValueLayout.JAVA_FLOAT.withName("cameraFovAngleVertical"),
            ValueLayout.JAVA_FLOAT.withName("viewSpaceToMetersFactor"),
            ValueLayout.JAVA_INT.withName("flags")
    ).withName("ffxDispatchDescUpscale");

    /** {@code struct ffxQueryDescGetVersions} (56 bytes, align 8). */
    public static final StructLayout FFX_QUERY_DESC_GET_VERSIONS = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.JAVA_LONG.withName("createDescType"),
            ValueLayout.ADDRESS.withName("device"),
            ValueLayout.ADDRESS.withName("outputCount"),
            ValueLayout.ADDRESS.withName("versionIds"),
            ValueLayout.ADDRESS.withName("versionNames")
    ).withName("ffxQueryDescGetVersions");

    /** {@code struct ffxQueryGetProviderVersion} (32 bytes, align 8). */
    public static final StructLayout FFX_QUERY_GET_PROVIDER_VERSION = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.JAVA_LONG.withName("versionId"),
            ValueLayout.ADDRESS.withName("versionName")
    ).withName("ffxQueryGetProviderVersion");

    /** {@code struct ffxOverrideVersion} (24 bytes, align 8). */
    public static final StructLayout FFX_OVERRIDE_VERSION = MemoryLayout.structLayout(
            FFX_API_HEADER.withName("header"),
            ValueLayout.JAVA_LONG.withName("versionId")
    ).withName("ffxOverrideVersion");

    // --- VarHandles for fast zero-overhead struct access ---
    public static final VarHandle HEADER_TYPE =
            FFX_API_HEADER.varHandle(MemoryLayout.PathElement.groupElement("type"));
    public static final VarHandle HEADER_PNEXT =
            FFX_API_HEADER.varHandle(MemoryLayout.PathElement.groupElement("pNext"));

    public static final VarHandle BACKEND_VK_DEVICE =
            FFX_CREATE_BACKEND_VK_DESC.varHandle(
                    MemoryLayout.PathElement.groupElement("deviceContext"),
                    MemoryLayout.PathElement.groupElement("vkDevice"));
    public static final VarHandle BACKEND_VK_PHYS_DEVICE =
            FFX_CREATE_BACKEND_VK_DESC.varHandle(
                    MemoryLayout.PathElement.groupElement("deviceContext"),
                    MemoryLayout.PathElement.groupElement("vkPhysicalDevice"));
    public static final VarHandle BACKEND_VK_PROC_ADDR =
            FFX_CREATE_BACKEND_VK_DESC.varHandle(
                    MemoryLayout.PathElement.groupElement("deviceContext"),
                    MemoryLayout.PathElement.groupElement("vkDeviceProcAddr"));

    public static void writeHeader(MemorySegment struct, long type, MemorySegment pNext) {
        struct.set(ValueLayout.JAVA_LONG, 0L, type);
        struct.set(ValueLayout.ADDRESS, 8L, pNext == null ? MemorySegment.NULL : pNext);
    }

    public static void writeResource(MemorySegment targetSlice, VulkanImageRef img, int ffxState, int extraUsage) {
        targetSlice.fill((byte) 0);
        if (img == null || !img.isPresent()) {
            return;
        }
        targetSlice.set(ValueLayout.ADDRESS, 0L, MemorySegment.ofAddress(img.vkImage()));
        targetSlice.set(ValueLayout.JAVA_INT, 8L, FFX_API_RESOURCE_TYPE_TEXTURE2D);
        targetSlice.set(ValueLayout.JAVA_INT, 12L, vkFormatToFfxSurfaceFormat(img.vkFormat()));
        targetSlice.set(ValueLayout.JAVA_INT, 16L, img.width());
        targetSlice.set(ValueLayout.JAVA_INT, 20L, img.height());
        targetSlice.set(ValueLayout.JAVA_INT, 24L, Math.max(1, img.arrayLayers()));
        targetSlice.set(ValueLayout.JAVA_INT, 28L, Math.max(1, img.mipLevels()));
        targetSlice.set(ValueLayout.JAVA_INT, 32L, 0); // flags = FFX_API_RESOURCE_FLAGS_NONE
        int usage = FFX_API_RESOURCE_USAGE_READ_ONLY | extraUsage;
        if ((img.usageFlags() & VK10.VK_IMAGE_USAGE_STORAGE_BIT) != 0) {
            usage |= FFX_API_RESOURCE_USAGE_UAV;
        }
        if ((img.usageFlags() & VK10.VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT) != 0) {
            usage |= FFX_API_RESOURCE_USAGE_DEPTHTARGET;
        }
        targetSlice.set(ValueLayout.JAVA_INT, 36L, usage);
        targetSlice.set(ValueLayout.JAVA_INT, 40L, ffxState);
    }

    /** Matches {@code ffxApiGetSurfaceFormatVK} in {@code ffx_api_vk.h}. */
    public static int vkFormatToFfxSurfaceFormat(int vkFormat) {
        return switch (vkFormat) {
            case VK10.VK_FORMAT_R32G32B32A32_SFLOAT -> FFX_API_SURFACE_FORMAT_R32G32B32A32_FLOAT;
            case VK10.VK_FORMAT_R16G16B16A16_SFLOAT -> FFX_API_SURFACE_FORMAT_R16G16B16A16_FLOAT;
            case VK10.VK_FORMAT_R32G32_SFLOAT -> FFX_API_SURFACE_FORMAT_R32G32_FLOAT;
            case VK10.VK_FORMAT_R8G8B8A8_UNORM -> FFX_API_SURFACE_FORMAT_R8G8B8A8_UNORM;
            case VK10.VK_FORMAT_R8G8B8A8_SNORM -> FFX_API_SURFACE_FORMAT_R8G8B8A8_SNORM;
            case VK10.VK_FORMAT_R8G8B8A8_SRGB -> FFX_API_SURFACE_FORMAT_R8G8B8A8_SRGB;
            case VK10.VK_FORMAT_B8G8R8A8_UNORM -> FFX_API_SURFACE_FORMAT_B8G8R8A8_UNORM;
            case VK10.VK_FORMAT_B8G8R8A8_SRGB -> FFX_API_SURFACE_FORMAT_B8G8R8A8_SRGB;
            case VK10.VK_FORMAT_B10G11R11_UFLOAT_PACK32 -> FFX_API_SURFACE_FORMAT_R11G11B10_FLOAT;
            case VK10.VK_FORMAT_A2B10G10R10_UNORM_PACK32 -> FFX_API_SURFACE_FORMAT_R10G10B10A2_UNORM;
            case VK10.VK_FORMAT_R16G16_SFLOAT -> FFX_API_SURFACE_FORMAT_R16G16_FLOAT;
            case VK10.VK_FORMAT_R16_SFLOAT -> FFX_API_SURFACE_FORMAT_R16_FLOAT;
            case VK10.VK_FORMAT_R16_UNORM, VK10.VK_FORMAT_D16_UNORM -> FFX_API_SURFACE_FORMAT_R16_UNORM;
            case VK10.VK_FORMAT_R8_UNORM -> FFX_API_SURFACE_FORMAT_R8_UNORM;
            case VK10.VK_FORMAT_R8G8_UNORM -> FFX_API_SURFACE_FORMAT_R8G8_UNORM;
            case VK10.VK_FORMAT_R32_SFLOAT, VK10.VK_FORMAT_D32_SFLOAT, VK10.VK_FORMAT_D32_SFLOAT_S8_UINT ->
                    FFX_API_SURFACE_FORMAT_R32_FLOAT;
            default -> FFX_API_SURFACE_FORMAT_UNKNOWN;
        };
    }
}
