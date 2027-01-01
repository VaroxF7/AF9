package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.VulkanImageRef;

import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.VarHandle;

/**
 * Exact Java 25 FFM ({@code java.lang.foreign.*}) C ABI layouts, GUIDs, and constants for
 * NVIDIA Streamline SDK 2.14.x ({@code sl_struct.h}, {@code sl_core_types.h}, {@code sl_consts.h},
 * {@code sl_helpers_vk.h}, {@code sl_dlss.h}, {@code sl_version.h}, {@code sl_result.h} — MIT licensed).
 *
 * <p>All struct byte sizes, alignments, and field offsets match the official 64-bit C++ standard-layout ABI.
 */
public final class StreamlineAbiLayouts {

    private StreamlineAbiLayouts() {
    }

    // --- SDK Version (sl_version.h: 2.14.16) ---
    public static final long SL_VERSION_MAJOR = 2L;
    public static final long SL_VERSION_MINOR = 14L;
    public static final long SL_VERSION_PATCH = 16L;
    public static final long SL_SDK_VERSION_MAGIC = 0xFEDCL;
    public static final long SL_SDK_VERSION =
            (SL_VERSION_MAJOR << 48) | (SL_VERSION_MINOR << 32) | (SL_VERSION_PATCH << 16) | SL_SDK_VERSION_MAGIC;

    // --- Struct versions ---
    public static final long K_STRUCT_VERSION_1 = 1L;
    public static final long K_STRUCT_VERSION_2 = 2L;
    public static final long K_STRUCT_VERSION_3 = 3L;

    // --- Result codes (sl_result.h) ---
    public static final int RESULT_OK = 0;

    // --- Feature IDs (sl_core_types.h) ---
    public static final int K_FEATURE_DLSS = 0;

    // --- Buffer types (sl_core_types.h) ---
    public static final int K_BUFFER_TYPE_DEPTH = 0;
    public static final int K_BUFFER_TYPE_MOTION_VECTORS = 1;
    public static final int K_BUFFER_TYPE_HUD_LESS_COLOR = 2;
    public static final int K_BUFFER_TYPE_SCALING_INPUT_COLOR = 3;
    public static final int K_BUFFER_TYPE_SCALING_OUTPUT_COLOR = 4;
    /** The only "trust the current frame more" mask that the DLSS plugin reads; it ignores the reactive mask (36). */
    public static final int K_BUFFER_TYPE_BIAS_CURRENT_COLOR_HINT = 29;
    public static final int K_BUFFER_TYPE_REACTIVE_MASK_HINT = 36;
    public static final int K_BUFFER_TYPE_TRANSPARENCY_AND_COMPOSITION_MASK_HINT = 37;

    // --- ResourceType (char / byte) ---
    public static final byte RESOURCE_TYPE_TEX2D = 0;
    public static final byte RESOURCE_TYPE_BUFFER = 1;

    // --- ResourceLifecycle (enum int32) ---
    public static final int RESOURCE_LIFECYCLE_ONLY_VALID_NOW = 0;
    public static final int RESOURCE_LIFECYCLE_VALID_UNTIL_PRESENT = 1;
    public static final int RESOURCE_LIFECYCLE_VALID_UNTIL_EVALUATE = 2;

    // --- RenderAPI / EngineType / LogLevel ---
    public static final int RENDER_API_D3D11 = 0;
    public static final int RENDER_API_D3D12 = 1;
    public static final int RENDER_API_VULKAN = 2;

    public static final int ENGINE_TYPE_CUSTOM = 0;
    public static final int LOG_LEVEL_OFF = 0;
    public static final int LOG_LEVEL_DEFAULT = 1;
    public static final int LOG_LEVEL_VERBOSE = 2;

    // --- PreferenceFlags (uint64) ---
    public static final long PREF_DISABLE_CL_STATE_TRACKING = 1L << 0;
    public static final long PREF_DISABLE_DEBUG_TEXT = 1L << 1;
    public static final long PREF_USE_MANUAL_HOOKING = 1L << 2;
    public static final long PREF_ALLOW_OTA = 1L << 3;
    public static final long PREF_LOAD_DOWNLOADED_PLUGINS = 1L << 6;
    public static final long PREF_USE_FRAME_BASED_RESOURCE_TAGGING = 1L << 7;

    // --- FeatureRequirementFlags (uint32) ---
    public static final int REQ_FLAG_VULKAN_SUPPORTED = 1 << 2;

    // --- Boolean (char / byte) ---
    public static final byte SL_FALSE = 0;
    public static final byte SL_TRUE = 1;
    public static final byte SL_INVALID = 2;

    // --- DLSSMode (uint32) ---
    public static final int DLSS_MODE_OFF = 0;
    public static final int DLSS_MODE_MAX_PERFORMANCE = 1;
    public static final int DLSS_MODE_BALANCED = 2;
    public static final int DLSS_MODE_MAX_QUALITY = 3;
    public static final int DLSS_MODE_ULTRA_PERFORMANCE = 4;
    public static final int DLSS_MODE_ULTRA_QUALITY = 5;
    public static final int DLSS_MODE_DLAA = 6;

    // --- DLSSPreset (uint32) ---
    public static final int DLSS_PRESET_DEFAULT = 0;
    public static final int DLSS_PRESET_J = 10;
    public static final int DLSS_PRESET_K = 11; // Transformer default for DLAA/Quality/Balanced
    public static final int DLSS_PRESET_L = 12; // Transformer default for Ultra Performance
    public static final int DLSS_PRESET_M = 13; // Transformer default for Performance

    public static final float INVALID_FLOAT = 3.40282346638528859811704183484516925440e38f;
    public static final int INVALID_UINT = 0xFFFFFFFF;

    // --- StructType GUIDs ---
    public record Guid(int data1, short data2, short data3, byte[] data4) {
    }

    public static final Guid GUID_VULKAN_INFO = new Guid(
            0x0EED6FD5, (short) 0x82CD, (short) 0x43A9,
            new byte[]{(byte) 0xBD, (byte) 0xB5, 0x47, (byte) 0xA5, (byte) 0xBA, 0x2F, 0x45, (byte) 0xD6});
    public static final Guid GUID_PREFERENCES = new Guid(
            0x1CA10965, (short) 0xBF8E, (short) 0x432B,
            new byte[]{(byte) 0x8D, (byte) 0xA1, 0x67, 0x16, (byte) 0xD8, 0x79, (byte) 0xFB, 0x14});
    public static final Guid GUID_FEATURE_REQUIREMENTS = new Guid(
            0x66714097, (short) 0xAC6D, (short) 0x4BC6,
            new byte[]{(byte) 0x89, 0x15, 0x1E, 0x0F, 0x55, (byte) 0xA6, (byte) 0xB6, 0x1F});
    public static final Guid GUID_ADAPTER_INFO = new Guid(
            0x0677315F, (short) 0xA746, (short) 0x4492,
            new byte[]{(byte) 0x9F, 0x42, (byte) 0xCB, 0x61, 0x42, (byte) 0xC9, (byte) 0xC3, (byte) 0xD4});
    public static final Guid GUID_VIEWPORT_HANDLE = new Guid(
            0x171B6435, (short) 0x9B3C, (short) 0x4FC8,
            new byte[]{(byte) 0x99, (byte) 0x94, (byte) 0xFB, (byte) 0xE5, 0x25, 0x69, (byte) 0xAA, (byte) 0xA4});
    public static final Guid GUID_RESOURCE = new Guid(
            0x3A9D70CF, (short) 0x2418, (short) 0x4B72,
            new byte[]{(byte) 0x83, (byte) 0x91, 0x13, (byte) 0xF8, 0x72, 0x1C, 0x72, 0x61});
    public static final Guid GUID_RESOURCE_TAG = new Guid(
            0x4C6A5AAD, (short) 0xB445, (short) 0x496C,
            new byte[]{(byte) 0x87, (byte) 0xFF, 0x1A, (byte) 0xF3, (byte) 0x84, 0x5B, (byte) 0xE6, 0x53});
    public static final Guid GUID_DLSS_OPTIONS = new Guid(
            0x6AC826E4, (short) 0x4C61, (short) 0x4101,
            new byte[]{(byte) 0xA9, 0x2D, 0x63, (byte) 0x8D, 0x42, 0x10, 0x57, (byte) 0xB8});
    public static final Guid GUID_CONSTANTS = new Guid(
            0xDCD35AD7, (short) 0x4E4A, (short) 0x4BAD,
            new byte[]{(byte) 0xA9, 0x0C, (byte) 0xE0, (byte) 0xC4, (byte) 0x9E, (byte) 0xB2, 0x3A, (byte) 0xFE});

    // =========================================================================
    // FFM StructLayouts (exact 64-bit C++ standard-layout ABI)
    // =========================================================================

    /** {@code sl::StructType} (16 bytes, align 4). */
    public static final StructLayout SL_STRUCT_TYPE = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("data1"),
            ValueLayout.JAVA_SHORT.withName("data2"),
            ValueLayout.JAVA_SHORT.withName("data3"),
            MemoryLayout.sequenceLayout(8, ValueLayout.JAVA_BYTE).withName("data4")
    ).withName("sl_StructType");

    /** {@code sl::BaseStructure} (32 bytes, align 8). */
    public static final StructLayout SL_BASE_STRUCTURE = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("next"),
            SL_STRUCT_TYPE.withName("structType"),
            ValueLayout.JAVA_LONG.withName("structVersion")
    ).withName("sl_BaseStructure");

    /** {@code sl::Version} (12 bytes, align 4). */
    public static final StructLayout SL_VERSION = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("major"),
            ValueLayout.JAVA_INT.withName("minor"),
            ValueLayout.JAVA_INT.withName("build")
    ).withName("sl_Version");

    /** {@code sl::Extent} (16 bytes, align 4). */
    public static final StructLayout SL_EXTENT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("top"),
            ValueLayout.JAVA_INT.withName("left"),
            ValueLayout.JAVA_INT.withName("width"),
            ValueLayout.JAVA_INT.withName("height")
    ).withName("sl_Extent");

    /** {@code sl::VulkanInfo} (96 bytes, align 8, version 3 — {@code sl_helpers_vk.h}). */
    public static final StructLayout SL_VULKAN_INFO = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.ADDRESS.withName("device"),
            ValueLayout.ADDRESS.withName("instance"),
            ValueLayout.ADDRESS.withName("physicalDevice"),
            ValueLayout.JAVA_INT.withName("computeQueueIndex"),
            ValueLayout.JAVA_INT.withName("computeQueueFamily"),
            ValueLayout.JAVA_INT.withName("graphicsQueueIndex"),
            ValueLayout.JAVA_INT.withName("graphicsQueueFamily"),
            ValueLayout.JAVA_INT.withName("opticalFlowQueueIndex"),
            ValueLayout.JAVA_INT.withName("opticalFlowQueueFamily"),
            ValueLayout.JAVA_BOOLEAN.withName("useNativeOpticalFlowMode"),
            MemoryLayout.paddingLayout(3),
            ValueLayout.JAVA_INT.withName("computeQueueCreateFlags"),
            ValueLayout.JAVA_INT.withName("graphicsQueueCreateFlags"),
            ValueLayout.JAVA_INT.withName("opticalFlowQueueCreateFlags")
    ).withName("sl_VulkanInfo");

    /** {@code sl::Preferences} (144 bytes, align 8, version 1 — {@code sl_core_types.h}). */
    public static final StructLayout SL_PREFERENCES = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.JAVA_BOOLEAN.withName("showConsole"),
            MemoryLayout.paddingLayout(3),
            ValueLayout.JAVA_INT.withName("logLevel"),
            ValueLayout.ADDRESS.withName("pathsToPlugins"),
            ValueLayout.JAVA_INT.withName("numPathsToPlugins"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("pathToLogsAndData"),
            ValueLayout.ADDRESS.withName("allocateCallback"),
            ValueLayout.ADDRESS.withName("releaseCallback"),
            ValueLayout.ADDRESS.withName("logMessageCallback"),
            ValueLayout.JAVA_LONG.withName("flags"),
            ValueLayout.ADDRESS.withName("featuresToLoad"),
            ValueLayout.JAVA_INT.withName("numFeaturesToLoad"),
            ValueLayout.JAVA_INT.withName("applicationId"),
            ValueLayout.JAVA_INT.withName("engine"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("engineVersion"),
            ValueLayout.ADDRESS.withName("projectId"),
            ValueLayout.JAVA_INT.withName("renderAPI"),
            MemoryLayout.paddingLayout(4)
    ).withName("sl_Preferences");

    /** {@code sl::FeatureRequirements} (184 bytes, align 8, version 2 — {@code sl_core_types.h}). */
    public static final StructLayout SL_FEATURE_REQUIREMENTS = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.JAVA_INT.withName("flags"),
            ValueLayout.JAVA_INT.withName("maxNumCPUThreads"),
            ValueLayout.JAVA_INT.withName("maxNumViewports"),
            ValueLayout.JAVA_INT.withName("numRequiredTags"),
            ValueLayout.ADDRESS.withName("requiredTags"),
            SL_VERSION.withName("osVersionDetected"),
            SL_VERSION.withName("osVersionRequired"),
            SL_VERSION.withName("driverVersionDetected"),
            SL_VERSION.withName("driverVersionRequired"),
            ValueLayout.JAVA_INT.withName("vkNumComputeQueuesRequired"),
            ValueLayout.JAVA_INT.withName("vkNumGraphicsQueuesRequired"),
            ValueLayout.JAVA_INT.withName("vkNumDeviceExtensions"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("vkDeviceExtensions"),
            ValueLayout.JAVA_INT.withName("vkNumInstanceExtensions"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("vkInstanceExtensions"),
            ValueLayout.JAVA_INT.withName("vkNumFeatures12"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("vkFeatures12"),
            ValueLayout.JAVA_INT.withName("vkNumFeatures13"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("vkFeatures13"),
            ValueLayout.JAVA_INT.withName("vkNumOpticalFlowQueuesRequired"),
            MemoryLayout.paddingLayout(4)
    ).withName("sl_FeatureRequirements");

    /** {@code sl::AdapterInfo} (56 bytes, align 8, version 1 — {@code sl_core_types.h}). */
    public static final StructLayout SL_ADAPTER_INFO = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.ADDRESS.withName("deviceLUID"),
            ValueLayout.JAVA_INT.withName("deviceLUIDSizeInBytes"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.ADDRESS.withName("vkPhysicalDevice")
    ).withName("sl_AdapterInfo");

    /** {@code sl::ViewportHandle} (40 bytes, align 8, version 1 — {@code sl_core_types.h}). */
    public static final StructLayout SL_VIEWPORT_HANDLE = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.JAVA_INT.withName("value"),
            MemoryLayout.paddingLayout(4)
    ).withName("sl_ViewportHandle");

    /** {@code sl::Resource} (112 bytes, align 8, version 1 — {@code sl_core_types.h}). */
    public static final StructLayout SL_RESOURCE = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.JAVA_BYTE.withName("type"),
            MemoryLayout.paddingLayout(7),
            ValueLayout.ADDRESS.withName("native"),
            ValueLayout.ADDRESS.withName("memory"),
            ValueLayout.ADDRESS.withName("view"),
            ValueLayout.JAVA_INT.withName("state"),
            ValueLayout.JAVA_INT.withName("width"),
            ValueLayout.JAVA_INT.withName("height"),
            ValueLayout.JAVA_INT.withName("nativeFormat"),
            ValueLayout.JAVA_INT.withName("mipLevels"),
            ValueLayout.JAVA_INT.withName("arrayLayers"),
            ValueLayout.JAVA_LONG.withName("gpuVirtualAddress"),
            ValueLayout.JAVA_INT.withName("flags"),
            ValueLayout.JAVA_INT.withName("usage"),
            ValueLayout.JAVA_SHORT.withName("internalFlags"),
            ValueLayout.JAVA_SHORT.withName("reserved"),
            MemoryLayout.paddingLayout(4)
    ).withName("sl_Resource");

    /** {@code sl::ResourceTag} (64 bytes, align 8, version 1 — {@code sl_core_types.h}). */
    public static final StructLayout SL_RESOURCE_TAG = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.ADDRESS.withName("resource"),
            ValueLayout.JAVA_INT.withName("type"),
            ValueLayout.JAVA_INT.withName("lifecycle"),
            SL_EXTENT.withName("extent")
    ).withName("sl_ResourceTag");

    /** {@code sl::DLSSOptions} (88 bytes, align 8, version 3 — {@code sl_dlss.h}). */
    public static final StructLayout SL_DLSS_OPTIONS = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            ValueLayout.JAVA_INT.withName("mode"),
            ValueLayout.JAVA_INT.withName("outputWidth"),
            ValueLayout.JAVA_INT.withName("outputHeight"),
            ValueLayout.JAVA_FLOAT.withName("sharpness"),
            ValueLayout.JAVA_FLOAT.withName("preExposure"),
            ValueLayout.JAVA_FLOAT.withName("exposureScale"),
            ValueLayout.JAVA_BYTE.withName("colorBuffersHDR"),
            ValueLayout.JAVA_BYTE.withName("indicatorInvertAxisX"),
            ValueLayout.JAVA_BYTE.withName("indicatorInvertAxisY"),
            MemoryLayout.paddingLayout(1),
            ValueLayout.JAVA_INT.withName("dlaaPreset"),
            ValueLayout.JAVA_INT.withName("qualityPreset"),
            ValueLayout.JAVA_INT.withName("balancedPreset"),
            ValueLayout.JAVA_INT.withName("performancePreset"),
            ValueLayout.JAVA_INT.withName("ultraPerformancePreset"),
            ValueLayout.JAVA_INT.withName("ultraQualityPreset"),
            ValueLayout.JAVA_BYTE.withName("useAutoExposure"),
            ValueLayout.JAVA_BYTE.withName("alphaUpscalingEnabled"),
            MemoryLayout.paddingLayout(2)
    ).withName("sl_DLSSOptions");

    /** {@code sl::Constants} (456 bytes, align 8, version 2 — {@code sl_consts.h}). */
    public static final StructLayout SL_CONSTANTS = MemoryLayout.structLayout(
            SL_BASE_STRUCTURE.withName("base"),
            MemoryLayout.sequenceLayout(16, ValueLayout.JAVA_FLOAT).withName("cameraViewToClip"),
            MemoryLayout.sequenceLayout(16, ValueLayout.JAVA_FLOAT).withName("clipToCameraView"),
            MemoryLayout.sequenceLayout(16, ValueLayout.JAVA_FLOAT).withName("clipToLensClip"),
            MemoryLayout.sequenceLayout(16, ValueLayout.JAVA_FLOAT).withName("clipToPrevClip"),
            MemoryLayout.sequenceLayout(16, ValueLayout.JAVA_FLOAT).withName("prevClipToClip"),
            MemoryLayout.sequenceLayout(2, ValueLayout.JAVA_FLOAT).withName("jitterOffset"),
            MemoryLayout.sequenceLayout(2, ValueLayout.JAVA_FLOAT).withName("mvecScale"),
            MemoryLayout.sequenceLayout(2, ValueLayout.JAVA_FLOAT).withName("cameraPinholeOffset"),
            MemoryLayout.sequenceLayout(3, ValueLayout.JAVA_FLOAT).withName("cameraPos"),
            MemoryLayout.sequenceLayout(3, ValueLayout.JAVA_FLOAT).withName("cameraUp"),
            MemoryLayout.sequenceLayout(3, ValueLayout.JAVA_FLOAT).withName("cameraRight"),
            MemoryLayout.sequenceLayout(3, ValueLayout.JAVA_FLOAT).withName("cameraFwd"),
            ValueLayout.JAVA_FLOAT.withName("cameraNear"),
            ValueLayout.JAVA_FLOAT.withName("cameraFar"),
            ValueLayout.JAVA_FLOAT.withName("cameraFOV"),
            ValueLayout.JAVA_FLOAT.withName("cameraAspectRatio"),
            ValueLayout.JAVA_FLOAT.withName("motionVectorsInvalidValue"),
            ValueLayout.JAVA_BYTE.withName("depthInverted"),
            ValueLayout.JAVA_BYTE.withName("cameraMotionIncluded"),
            ValueLayout.JAVA_BYTE.withName("motionVectors3D"),
            ValueLayout.JAVA_BYTE.withName("reset"),
            ValueLayout.JAVA_BYTE.withName("orthographicProjection"),
            ValueLayout.JAVA_BYTE.withName("motionVectorsDilated"),
            ValueLayout.JAVA_BYTE.withName("motionVectorsJittered"),
            MemoryLayout.paddingLayout(1),
            ValueLayout.JAVA_FLOAT.withName("minRelativeLinearDepthObjectSeparation")
    ).withName("sl_Constants");

    // --- Selected VarHandles ---
    public static final VarHandle VK_INFO_DEVICE = SL_VULKAN_INFO.varHandle(MemoryLayout.PathElement.groupElement("device"));
    public static final VarHandle VK_INFO_INSTANCE = SL_VULKAN_INFO.varHandle(MemoryLayout.PathElement.groupElement("instance"));
    public static final VarHandle VK_INFO_PHYS_DEVICE = SL_VULKAN_INFO.varHandle(MemoryLayout.PathElement.groupElement("physicalDevice"));

    public static void writeBaseHeader(MemorySegment struct, Guid guid, long structVersion, MemorySegment next) {
        struct.set(ValueLayout.ADDRESS, 0L, next == null ? MemorySegment.NULL : next);
        struct.set(ValueLayout.JAVA_INT, 8L, guid.data1());
        struct.set(ValueLayout.JAVA_SHORT, 12L, guid.data2());
        struct.set(ValueLayout.JAVA_SHORT, 14L, guid.data3());
        for (int i = 0; i < 8; i++) {
            struct.set(ValueLayout.JAVA_BYTE, 16L + i, guid.data4()[i]);
        }
        struct.set(ValueLayout.JAVA_LONG, 24L, structVersion);
    }

    public static void writeVulkanResource(MemorySegment resourceSeg, VulkanImageRef img) {
        resourceSeg.fill((byte) 0);
        writeBaseHeader(resourceSeg, GUID_RESOURCE, K_STRUCT_VERSION_1, MemorySegment.NULL);
        if (img == null || !img.isPresent()) {
            return;
        }
        resourceSeg.set(ValueLayout.JAVA_BYTE, 32L, RESOURCE_TYPE_TEX2D);
        resourceSeg.set(ValueLayout.ADDRESS, 40L, MemorySegment.ofAddress(img.vkImage()));
        resourceSeg.set(ValueLayout.ADDRESS, 48L, MemorySegment.ofAddress(img.vkDeviceMemory()));
        resourceSeg.set(ValueLayout.ADDRESS, 56L, MemorySegment.ofAddress(img.vkImageView()));
        resourceSeg.set(ValueLayout.JAVA_INT, 64L, img.vkImageLayout());
        resourceSeg.set(ValueLayout.JAVA_INT, 68L, img.width());
        resourceSeg.set(ValueLayout.JAVA_INT, 72L, img.height());
        resourceSeg.set(ValueLayout.JAVA_INT, 76L, img.vkFormat());
        resourceSeg.set(ValueLayout.JAVA_INT, 80L, Math.max(1, img.mipLevels()));
        resourceSeg.set(ValueLayout.JAVA_INT, 84L, Math.max(1, img.arrayLayers()));
        resourceSeg.set(ValueLayout.JAVA_LONG, 88L, 0L);
        resourceSeg.set(ValueLayout.JAVA_INT, 96L, img.createFlags());
        resourceSeg.set(ValueLayout.JAVA_INT, 100L, img.usageFlags());
    }

    public static void writeResourceTag(
            MemorySegment tagSeg,
            MemorySegment resourcePtr,
            int bufferType,
            int lifecycle,
            int width,
            int height
    ) {
        tagSeg.fill((byte) 0);
        writeBaseHeader(tagSeg, GUID_RESOURCE_TAG, K_STRUCT_VERSION_1, MemorySegment.NULL);
        tagSeg.set(ValueLayout.ADDRESS, 32L, resourcePtr == null ? MemorySegment.NULL : resourcePtr);
        tagSeg.set(ValueLayout.JAVA_INT, 40L, bufferType);
        tagSeg.set(ValueLayout.JAVA_INT, 44L, lifecycle);
        tagSeg.set(ValueLayout.JAVA_INT, 48L, 0); // top
        tagSeg.set(ValueLayout.JAVA_INT, 52L, 0); // left
        tagSeg.set(ValueLayout.JAVA_INT, 56L, width);
        tagSeg.set(ValueLayout.JAVA_INT, 60L, height);
    }

    /**
     * Writes a JOML-style matrix into a {@code sl::float4x4}.
     *
     * <p>JOML stores {@code M} column by column for {@code M * v}. Streamline stores rows for {@code v * M}
     * (see {@code sl_matrix_helpers.h}), which is the transpose of a transpose: the 16 floats are identical,
     * so they are copied in order and must NOT be transposed again.
     */
    public static void writeMatrix(MemorySegment seg, long offsetBytes, float[] colMajor16) {
        for (int i = 0; i < 16; i++) {
            float value = colMajor16 != null && colMajor16.length >= 16 ? colMajor16[i] : (i % 5 == 0 ? 1.0f : 0.0f);
            seg.set(ValueLayout.JAVA_FLOAT, offsetBytes + i * 4L, value);
        }
    }

    private static final String[] RESULT_NAMES = {
            "Ok", "ErrorIO", "ErrorDriverOutOfDate", "ErrorOSOutOfDate", "ErrorOSDisabledHWS", "ErrorDeviceNotCreated",
            "ErrorNoSupportedAdapterFound", "ErrorAdapterNotSupported", "ErrorNoPlugins", "ErrorVulkanAPI", "ErrorDXGIAPI",
            "ErrorD3DAPI", "ErrorNRDAPI", "ErrorNVAPI", "ErrorReflexAPI", "ErrorNGXFailed", "ErrorJSONParsing",
            "ErrorMissingProxy", "ErrorMissingResourceState", "ErrorInvalidIntegration", "ErrorMissingInputParameter",
            "ErrorNotInitialized", "ErrorComputeFailed", "ErrorInitNotCalled", "ErrorExceptionHandler",
            "ErrorInvalidParameter", "ErrorMissingConstants", "ErrorDuplicatedConstants", "ErrorMissingOrInvalidAPI",
            "ErrorCommonConstantsMissing", "ErrorUnsupportedInterface", "ErrorFeatureMissing", "ErrorFeatureNotSupported",
            "ErrorFeatureMissingHooks", "ErrorFeatureFailedToLoad", "ErrorFeatureWrongPriority",
            "ErrorFeatureMissingDependency", "ErrorFeatureManagerInvalidState", "ErrorInvalidState", "WarnOutOfVRAM"
    };

    /** Name of an {@code sl::Result} (sl_result.h) for logs and the settings page. */
    public static String resultName(int result) {
        return result >= 0 && result < RESULT_NAMES.length ? RESULT_NAMES[result] : "result " + result;
    }
}
