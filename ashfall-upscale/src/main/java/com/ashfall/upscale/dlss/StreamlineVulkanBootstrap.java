package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Owns the process-wide NVIDIA Streamline state (manual Vulkan hooking).
 *
 * <ol>
 *   <li>Before {@code vkCreateInstance}: {@code slInit}, then ask what DLSS needs from Vulkan.</li>
 *   <li>Device creation: the extensions and features are offered to Blaze3D as one optional feature set, for NVIDIA only.</li>
 *   <li>After device creation: {@code slSetVulkanInfo}; from then on every present goes through Streamline.</li>
 * </ol>
 * Each step that fails leaves a readable {@link #status()} and the game carries on without DLSS.
 */
public final class StreamlineVulkanBootstrap {

    private static final Logger LOGGER = LoggerFactory.getLogger("AshfallUpscale/DLSS");

    /**
     * NGX identifies the application by this ID plus the engine version. Production Streamline builds turn DLSS off
     * when neither it nor an NVIDIA-issued application ID is set. Random, but must stay the same between releases.
     */
    static final String PROJECT_ID = "7c0f2a4e-5b1d-4c86-9f3a-2de86b71a9c4";
    static final String ENGINE_VERSION = "26.4";

    private static final String EXT_BUFFER_DEVICE_ADDRESS = "VK_EXT_buffer_device_address";
    private static final String KHR_BUFFER_DEVICE_ADDRESS = "VK_KHR_buffer_device_address";

    private static final StreamlineVulkanBootstrap INSTANCE = new StreamlineVulkanBootstrap();

    private final Object lock = new Object();
    private StreamlineNativeBindings bindings;
    private boolean initialized;
    private volatile boolean dlssRequirementsReady;
    private volatile boolean deviceFeaturesEnabled;
    private volatile MethodHandle queuePresent;
    private volatile String status = "Minecraft is not using its Vulkan renderer";
    private List<String> requiredInstanceExtensions = List.of();
    private List<String> requiredDeviceExtensions = List.of();
    private List<String> requiredVulkan12Features = List.of();

    public static StreamlineVulkanBootstrap get() {
        return INSTANCE;
    }

    /** Must run before the Vulkan instance exists. Later calls return the first result. */
    public boolean initializeEarly(List<Path> nativeSearchDirs) {
        synchronized (lock) {
            if (initialized) {
                return dlssRequirementsReady;
            }
            initialized = true;
            StreamlineNatives.Lookup natives = StreamlineNatives.locate(nativeSearchDirs);
            if (natives.interposer() == null) {
                return fail(natives.problem());
            }
            return initialize(natives.interposer());
        }
    }

    boolean initialize(Path interposer) {
        synchronized (lock) {
            initialized = true;
            try (Arena arena = Arena.ofConfined()) {
                bindings = StreamlineNativeBindings.load(interposer);
                int rc = bindings.init(buildPreferences(arena), StreamlineAbiLayouts.SL_SDK_VERSION);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return fail("Streamline did not start: " + StreamlineAbiLayouts.resultName(rc));
                }
                return queryRequirements(arena);
            } catch (Throwable t) {
                LOGGER.warn("Streamline start failed", t);
                return fail("Streamline did not start: " + t);
            }
        }
    }

    private static MemorySegment buildPreferences(Arena arena) {
        MemorySegment features = arena.allocateFrom(ValueLayout.JAVA_INT, StreamlineAbiLayouts.K_FEATURE_DLSS);
        MemorySegment prefs = arena.allocate(StreamlineAbiLayouts.SL_PREFERENCES);
        StreamlineAbiLayouts.writeBaseHeader(
                prefs, StreamlineAbiLayouts.GUID_PREFERENCES, StreamlineAbiLayouts.K_STRUCT_VERSION_1, MemorySegment.NULL);
        prefs.set(ValueLayout.JAVA_INT, 36L, StreamlineAbiLayouts.LOG_LEVEL_DEFAULT);
        prefs.set(ValueLayout.ADDRESS, 56L, logDirectory(arena));
        prefs.set(ValueLayout.JAVA_LONG, 88L, StreamlineAbiLayouts.PREF_DISABLE_CL_STATE_TRACKING
                | StreamlineAbiLayouts.PREF_USE_MANUAL_HOOKING
                | StreamlineAbiLayouts.PREF_USE_FRAME_BASED_RESOURCE_TAGGING);
        prefs.set(ValueLayout.ADDRESS, 96L, features);
        prefs.set(ValueLayout.JAVA_INT, 104L, 1);
        prefs.set(ValueLayout.JAVA_INT, 112L, StreamlineAbiLayouts.ENGINE_TYPE_CUSTOM);
        prefs.set(ValueLayout.ADDRESS, 120L, arena.allocateFrom(ENGINE_VERSION));
        prefs.set(ValueLayout.ADDRESS, 128L, arena.allocateFrom(PROJECT_ID));
        prefs.set(ValueLayout.JAVA_INT, 136L, StreamlineAbiLayouts.RENDER_API_VULKAN);
        return prefs;
    }

    /** Streamline writes its own log here; without it a failure on a player's PC cannot be diagnosed. */
    private static MemorySegment logDirectory(Arena arena) {
        try {
            Path dir = Files.createDirectories(Path.of("logs", "streamline").toAbsolutePath());
            return arena.allocateFrom(dir.toString(), StandardCharsets.UTF_16LE); // wchar_t* on Windows
        } catch (Exception e) {
            return MemorySegment.NULL;
        }
    }

    private boolean queryRequirements(Arena arena) {
        MemorySegment reqs = arena.allocate(StreamlineAbiLayouts.SL_FEATURE_REQUIREMENTS);
        StreamlineAbiLayouts.writeBaseHeader(reqs, StreamlineAbiLayouts.GUID_FEATURE_REQUIREMENTS,
                StreamlineAbiLayouts.K_STRUCT_VERSION_2, MemorySegment.NULL);
        int rc = bindings.getFeatureRequirements(StreamlineAbiLayouts.K_FEATURE_DLSS, reqs);
        if (rc != StreamlineAbiLayouts.RESULT_OK) {
            return fail("Streamline could not load DLSS: " + StreamlineAbiLayouts.resultName(rc));
        }
        if ((reqs.get(ValueLayout.JAVA_INT, 32L) & StreamlineAbiLayouts.REQ_FLAG_VULKAN_SUPPORTED) == 0) {
            return fail("this DLSS version does not support Vulkan");
        }
        int extraQueues = reqs.get(ValueLayout.JAVA_INT, 104L) + reqs.get(ValueLayout.JAVA_INT, 108L);
        List<String> vulkan13 = readCStringArray(reqs.get(ValueLayout.ADDRESS, 168L), reqs.get(ValueLayout.JAVA_INT, 160L));
        if (extraQueues != 0 || !vulkan13.isEmpty()) {
            // DLSS Super Resolution asks for neither today; refuse rather than run it on a device it was not promised.
            return fail("this DLSS version needs Vulkan features the mod does not provide: queues=" + extraQueues + " " + vulkan13);
        }
        requiredDeviceExtensions = resolveDeviceExtensions(
                readCStringArray(reqs.get(ValueLayout.ADDRESS, 120L), reqs.get(ValueLayout.JAVA_INT, 112L)));
        requiredInstanceExtensions = readCStringArray(reqs.get(ValueLayout.ADDRESS, 136L), reqs.get(ValueLayout.JAVA_INT, 128L));
        requiredVulkan12Features = readCStringArray(reqs.get(ValueLayout.ADDRESS, 152L), reqs.get(ValueLayout.JAVA_INT, 144L));
        dlssRequirementsReady = true;
        status = "waiting for the graphics device";
        LOGGER.info("Streamline started. DLSS needs device extensions {} and features {}",
                requiredDeviceExtensions, requiredVulkan12Features);
        return true;
    }

    /**
     * DLSS lists the old EXT buffer-address extension, which Vulkan forbids together with the core 1.2
     * {@code bufferDeviceAddress} feature it also asks for. Streamline's own device wrapper swaps it for KHR too.
     */
    static List<String> resolveDeviceExtensions(List<String> requested) {
        LinkedHashSet<String> out = new LinkedHashSet<>(requested);
        if (out.remove(EXT_BUFFER_DEVICE_ADDRESS)) {
            out.add(KHR_BUFFER_DEVICE_ADDRESS);
        }
        return List.copyOf(out);
    }

    /** Instance extensions to enable for DLSS, or none when this Vulkan loader lacks one, which rules DLSS out. */
    public List<String> instanceExtensions(Set<String> available) {
        synchronized (lock) {
            if (!dlssRequirementsReady) {
                return List.of();
            }
            if (!available.containsAll(requiredInstanceExtensions)) {
                fail("the Vulkan driver lacks an instance extension DLSS needs: " + requiredInstanceExtensions);
                return List.of();
            }
            return requiredInstanceExtensions;
        }
    }

    /** Called with whether Blaze3D enabled the DLSS feature set on the device it is about to create. */
    public void onDeviceFeaturesChosen(int vendorId, boolean enabled) {
        deviceFeaturesEnabled = enabled;
        if (vendorId != VulkanDeviceHandles.VENDOR_NVIDIA) {
            status = "it needs an NVIDIA RTX graphics card";
        } else if (dlssRequirementsReady && !enabled) {
            status = "this graphics card or driver lacks the Vulkan features DLSS needs";
        }
    }

    /** Hands the created device to Streamline. Returns an empty string, or why DLSS cannot run. */
    String attachDevice(VulkanDeviceHandles handles) {
        synchronized (lock) {
            if (!dlssRequirementsReady || !deviceFeaturesEnabled) {
                return status;
            }
            if (queuePresent != null) {
                return "";
            }
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment info = arena.allocate(StreamlineAbiLayouts.SL_VULKAN_INFO);
                StreamlineAbiLayouts.writeBaseHeader(info, StreamlineAbiLayouts.GUID_VULKAN_INFO,
                        StreamlineAbiLayouts.K_STRUCT_VERSION_3, MemorySegment.NULL);
                info.set(ValueLayout.ADDRESS, 32L, MemorySegment.ofAddress(handles.vkDevice()));
                info.set(ValueLayout.ADDRESS, 40L, MemorySegment.ofAddress(handles.vkInstance()));
                info.set(ValueLayout.ADDRESS, 48L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));
                info.set(ValueLayout.JAVA_INT, 56L, handles.effectiveComputeQueueIndex());
                info.set(ValueLayout.JAVA_INT, 60L, handles.effectiveComputeQueueFamily());
                info.set(ValueLayout.JAVA_INT, 64L, handles.graphicsQueueIndex());
                info.set(ValueLayout.JAVA_INT, 68L, handles.graphicsQueueFamily());
                int rc = bindings.setVulkanInfo(info);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return status = "Streamline refused the graphics device: " + StreamlineAbiLayouts.resultName(rc);
                }

                MemorySegment adapter = arena.allocate(StreamlineAbiLayouts.SL_ADAPTER_INFO);
                StreamlineAbiLayouts.writeBaseHeader(adapter, StreamlineAbiLayouts.GUID_ADAPTER_INFO,
                        StreamlineAbiLayouts.K_STRUCT_VERSION_1, MemorySegment.NULL);
                adapter.set(ValueLayout.ADDRESS, 48L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));
                rc = bindings.isFeatureSupported(StreamlineAbiLayouts.K_FEATURE_DLSS, adapter);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return status = "DLSS is not supported here: " + StreamlineAbiLayouts.resultName(rc);
                }
                MethodHandle present = bindings.resolveQueuePresent(handles.vkDevice());
                if (present == null) {
                    return status = "Streamline has no present function for this device";
                }
                queuePresent = present;
                status = "ready";
                LOGGER.info("DLSS is available on {}", handles.deviceName());
                return "";
            } catch (Throwable t) {
                LOGGER.warn("Handing the device to Streamline failed", t);
                return status = "Streamline refused the graphics device: " + t;
            }
        }
    }

    /**
     * True while frames must be presented through {@link #queuePresent}. Minecraft must then not use its DXGI window
     * surface, because that one never calls {@code vkQueuePresentKHR}.
     */
    public boolean ownsPresent() {
        return queuePresent != null;
    }

    /** Presents through Streamline. Only valid while {@link #ownsPresent()} is true. */
    public int queuePresent(long vkQueue, long vkPresentInfo) {
        try {
            return (int) queuePresent.invokeExact(MemorySegment.ofAddress(vkQueue), MemorySegment.ofAddress(vkPresentInfo));
        } catch (Throwable t) {
            throw new IllegalStateException("Streamline vkQueuePresentKHR failed", t);
        }
    }

    private boolean fail(String reason) {
        status = reason;
        dlssRequirementsReady = false;
        LOGGER.info("DLSS unavailable: {}", reason);
        if (bindings != null) {
            try {
                bindings.shutdown();
            } catch (Throwable t) {
                LOGGER.debug("slShutdown after a failed start", t);
            }
            bindings.close();
            bindings = null;
        }
        return false;
    }

    static List<String> readCStringArray(MemorySegment array, int count) {
        if (count <= 0 || array.equals(MemorySegment.NULL)) {
            return List.of();
        }
        MemorySegment pointers = array.reinterpret(count * ValueLayout.ADDRESS.byteSize());
        List<String> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(pointers.getAtIndex(ValueLayout.ADDRESS, i).reinterpret(256).getString(0L));
        }
        return List.copyOf(out);
    }

    StreamlineNativeBindings bindings() {
        return bindings;
    }

    /** Player-readable reason why DLSS is or is not available. */
    public String status() {
        return status;
    }

    public boolean isDlssRequirementsReady() {
        return dlssRequirementsReady;
    }

    public boolean isDlssVisibleOnCurrentGpu() {
        return queuePresent != null;
    }

    public List<String> requiredDeviceExtensions() {
        return requiredDeviceExtensions;
    }

    public List<String> requiredVulkan12Features() {
        return requiredVulkan12Features;
    }

    /** Must run before the Vulkan device is destroyed. */
    public void shutdown() {
        synchronized (lock) {
            queuePresent = null;
            dlssRequirementsReady = false;
            deviceFeaturesEnabled = false;
            if (bindings != null) {
                try {
                    bindings.shutdown();
                } catch (Throwable t) {
                    LOGGER.warn("slShutdown failed", t);
                }
                bindings.close();
                bindings = null;
            }
        }
    }
}
