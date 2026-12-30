package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.VulkanDeviceHandles;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Early Blaze3D {@code VulkanBackend} startup hook for NVIDIA Streamline Manual Vulkan Hooking.
 *
 * <p>Lifecycle:
 * <ol>
 *   <li>Before {@code vkCreateInstance}: calls {@code slInit} with {@code eUseManualHooking | eUseFrameBasedResourceTagging}
 *       and {@code RenderAPI::eVulkan}, then queries {@code slGetFeatureRequirements(kFeatureDLSS)}.</li>
 *   <li>During {@code vkCreateInstance} & {@code vkCreateDevice}: appends ONLY those queried Streamline
 *       extensions ({@code VK_NVX_binary_import}, {@code VK_NVX_image_view_handle}, {@code VK_KHR_push_descriptor}, etc.)
 *       that are genuinely supported by the target {@code VkPhysicalDevice} — cleanly hiding DLSS on
 *       AMD RX 9070 XT, Intel, and MoltenVK GPUs with zero errors!</li>
 * </ol>
 */
public final class StreamlineVulkanBootstrap {

    /** Well-known NVIDIA DLSS Vulkan device extensions checked during filtering. */
    public static final Set<String> CANONICAL_DLSS_DEVICE_EXTENSIONS = Set.of(
            "VK_NVX_binary_import",
            "VK_NVX_image_view_handle",
            "VK_KHR_push_descriptor",
            "VK_KHR_buffer_device_address"
    );

    private static volatile StreamlineVulkanBootstrap INSTANCE;

    private final Object lock = new Object();
    private StreamlineNativeBindings bindings;
    private boolean initialized = false;
    private boolean dlssRequirementsReady = false;
    private List<String> requiredInstanceExtensions = List.of();
    private List<String> requiredDeviceExtensions = List.of();
    private int extraComputeQueuesRequired = 0;
    private int extraGraphicsQueuesRequired = 0;
    private boolean dlssVisibleOnCurrentGpu = false;

    public static StreamlineVulkanBootstrap get() {
        StreamlineVulkanBootstrap inst = INSTANCE;
        if (inst == null) {
            synchronized (StreamlineVulkanBootstrap.class) {
                inst = INSTANCE;
                if (inst == null) {
                    inst = new StreamlineVulkanBootstrap();
                    INSTANCE = inst;
                }
            }
        }
        return inst;
    }

    /**
     * Initializes Streamline in Manual Vulkan Hooking mode and queries DLSS Vulkan extension requirements.
     * Safe to call on any GPU/OS; returns {@code false} silently when Streamline DLL/SO is absent.
     */
    public boolean initializeEarly(List<Path> nativeSearchDirs) {
        synchronized (lock) {
            if (initialized) {
                return dlssRequirementsReady;
            }
            initialized = true;
            Optional<StreamlineNativeBindings> loaded = StreamlineNativeBindings.tryLoad(nativeSearchDirs);
            if (loaded.isEmpty()) {
                return false;
            }
            this.bindings = loaded.get();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment features = arena.allocate(ValueLayout.JAVA_INT, 1);
                features.set(ValueLayout.JAVA_INT, 0L, StreamlineAbiLayouts.K_FEATURE_DLSS);

                MemorySegment engineVer = arena.allocateFrom("Ashfall-MC26.4-Vulkan");
                MemorySegment prefs = arena.allocate(StreamlineAbiLayouts.SL_PREFERENCES);
                prefs.fill((byte) 0);
                StreamlineAbiLayouts.writeBaseHeader(
                        prefs, StreamlineAbiLayouts.GUID_PREFERENCES, StreamlineAbiLayouts.K_STRUCT_VERSION_1, MemorySegment.NULL);
                prefs.set(ValueLayout.JAVA_BOOLEAN, 32L, false); // showConsole
                prefs.set(ValueLayout.JAVA_INT, 36L, StreamlineAbiLayouts.LOG_LEVEL_DEFAULT);
                long flags = StreamlineAbiLayouts.PREF_DISABLE_CL_STATE_TRACKING
                        | StreamlineAbiLayouts.PREF_USE_MANUAL_HOOKING
                        | StreamlineAbiLayouts.PREF_USE_FRAME_BASED_RESOURCE_TAGGING;
                prefs.set(ValueLayout.JAVA_LONG, 88L, flags);
                prefs.set(ValueLayout.ADDRESS, 96L, features);
                prefs.set(ValueLayout.JAVA_INT, 104L, 1);
                prefs.set(ValueLayout.JAVA_INT, 108L, 0); // applicationId (custom engine)
                prefs.set(ValueLayout.JAVA_INT, 112L, StreamlineAbiLayouts.ENGINE_TYPE_CUSTOM);
                prefs.set(ValueLayout.ADDRESS, 120L, engineVer);
                prefs.set(ValueLayout.JAVA_INT, 136L, StreamlineAbiLayouts.RENDER_API_VULKAN);

                int rc = bindings.init(prefs, StreamlineAbiLayouts.SL_SDK_VERSION);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    closeBindings();
                    return false;
                }

                MemorySegment reqs = arena.allocate(StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS);
                reqs.fill((byte) 0);
                StreamlineAbiLayouts.writeBaseHeader(
                        reqs, StreamlineAbiLayouts.GUID_FEATURE_REQUIREMENTS, StreamlineAbiLayouts.K_STRUCT_VERSION_2, MemorySegment.NULL);
                rc = bindings.getFeatureRequirements(StreamlineAbiLayouts.K_FEATURE_DLSS, reqs);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return false;
                }
                int reqFlags = reqs.get(ValueLayout.JAVA_INT, 32L);
                if ((reqFlags & StreamlineAbiLayouts.REQ_FLAG_VULKAN_SUPPORTED) == 0) {
                    return false;
                }
                this.extraComputeQueuesRequired = reqs.get(ValueLayout.JAVA_INT, 104L);
                this.extraGraphicsQueuesRequired = reqs.get(ValueLayout.JAVA_INT, 108L);
                int devExtCount = reqs.get(ValueLayout.JAVA_INT, 112L);
                MemorySegment devExtPtr = reqs.get(ValueLayout.ADDRESS, 120L);
                int instExtCount = reqs.get(ValueLayout.JAVA_INT, 128L);
                MemorySegment instExtPtr = reqs.get(ValueLayout.ADDRESS, 136L);

                this.requiredDeviceExtensions = readCStringArray(devExtPtr, devExtCount);
                this.requiredInstanceExtensions = readCStringArray(instExtPtr, instExtCount);
                this.dlssRequirementsReady = true;
                return true;
            } catch (Throwable ignored) {
                closeBindings();
                return false;
            }
        }
    }

    /**
     * Appends Streamline's queried {@code VkInstance} extensions ONLY when supported by the Vulkan loader.
     */
    public List<String> mergeSupportedInstanceExtensions(
            List<String> baseExtensions,
            Set<String> availableInstanceExtensions
    ) {
        return filterAndMerge(baseExtensions, requiredInstanceExtensions, availableInstanceExtensions);
    }

    /**
     * Appends Streamline's queried {@code VkDevice} extensions ONLY when:
     * <ul>
     *   <li>The physical device is an NVIDIA GPU ({@code vendorId == 0x10DE}), AND</li>
     *   <li>ALL queried Streamline device extensions are present in {@code availableDeviceExtensions}.</li>
     * </ul>
     * On non-NVIDIA GPUs (AMD RX 9070 XT, Intel, MoltenVK) returns {@code baseExtensions} untouched
     * and marks DLSS hidden so it never appears in Settings UI or causes Vulkan creation failures.
     */
    public List<String> mergeSupportedDeviceExtensions(
            int physicalDeviceVendorId,
            List<String> baseExtensions,
            Set<String> availableDeviceExtensions
    ) {
        if (physicalDeviceVendorId != VulkanDeviceHandles.VENDOR_NVIDIA
                || !dlssRequirementsReady
                || availableDeviceExtensions == null) {
            this.dlssVisibleOnCurrentGpu = false;
            return baseExtensions == null ? List.of() : List.copyOf(baseExtensions);
        }
        // Verify every required DLSS extension is supported by this VkPhysicalDevice
        for (String reqExt : requiredDeviceExtensions) {
            if (!availableDeviceExtensions.contains(reqExt)) {
                this.dlssVisibleOnCurrentGpu = false;
                return baseExtensions == null ? List.of() : List.copyOf(baseExtensions);
            }
        }
        this.dlssVisibleOnCurrentGpu = true;
        return filterAndMerge(baseExtensions, requiredDeviceExtensions, availableDeviceExtensions);
    }

    /**
     * Pure filtering utility usable both at runtime and in unit tests.
     */
    public static List<String> filterAndMerge(
            List<String> baseExtensions,
            List<String> requestedExtensions,
            Set<String> supportedExtensions
    ) {
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (baseExtensions != null) {
            merged.addAll(baseExtensions);
        }
        if (requestedExtensions != null && supportedExtensions != null) {
            for (String ext : requestedExtensions) {
                if (ext != null && supportedExtensions.contains(ext)) {
                    merged.add(ext);
                }
            }
        }
        return List.copyOf(merged);
    }

    private static List<String> readCStringArray(MemorySegment ptrArray, int count) {
        if (count <= 0 || ptrArray == null || ptrArray.equals(MemorySegment.NULL)) {
            return List.of();
        }
        int safeCount = Math.min(count, 64);
        MemorySegment arraySeg = ptrArray.reinterpret((long) safeCount * ValueLayout.ADDRESS.byteSize());
        List<String> out = new ArrayList<>(safeCount);
        for (int i = 0; i < safeCount; i++) {
            MemorySegment strPtr = arraySeg.getAtIndex(ValueLayout.ADDRESS, i);
            if (strPtr != null && !strPtr.equals(MemorySegment.NULL)) {
                out.add(strPtr.reinterpret(256).getString(0L));
            }
        }
        return Collections.unmodifiableList(out);
    }

    public StreamlineNativeBindings bindings() {
        return bindings;
    }

    public boolean isDlssRequirementsReady() {
        return dlssRequirementsReady;
    }

    public boolean isDlssVisibleOnCurrentGpu() {
        return dlssVisibleOnCurrentGpu;
    }

    public List<String> requiredInstanceExtensions() {
        return requiredInstanceExtensions;
    }

    public List<String> requiredDeviceExtensions() {
        return requiredDeviceExtensions;
    }

    public int extraComputeQueuesRequired() {
        return extraComputeQueuesRequired;
    }

    public int extraGraphicsQueuesRequired() {
        return extraGraphicsQueuesRequired;
    }

    public void shutdown() {
        synchronized (lock) {
            if (bindings != null) {
                try {
                    bindings.shutdown();
                } catch (Throwable ignored) {
                }
            }
            closeBindings();
            initialized = false;
            dlssRequirementsReady = false;
            dlssVisibleOnCurrentGpu = false;
        }
    }

    private void closeBindings() {
        if (bindings != null) {
            bindings.close();
            bindings = null;
        }
    }
}
