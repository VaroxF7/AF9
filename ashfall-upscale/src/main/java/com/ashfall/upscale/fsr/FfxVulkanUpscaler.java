package com.ashfall.upscale.fsr;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;
import com.ashfall.upscale.pipeline.VulkanRuntime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AMD FSR SDK 2.4 upscaler on Vulkan, called through Java's foreign function API.
 *
 * <p>The bundled {@code amd_fidelityfx_upscaler_vk.dll} contains FSR 4.1.2 and FSR 3.1. Without a version
 * override the SDK picks the best one the GPU supports (FSR 4 on RDNA 4), or a newer one from the driver.
 */
public final class FfxVulkanUpscaler implements IVulkanUpscaler {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");

    private static final Set<String> SDK_MESSAGES = ConcurrentHashMap.newKeySet();

    private record Provider(long id, String name) {
    }

    private final List<Path> nativeSearchDirs;
    private FfxNativeBindings bindings;
    private VulkanDeviceHandles deviceHandles;
    private Arena contextArena;
    private MemorySegment ffxContextSlot;
    private boolean contextCreated = false;
    private boolean allowMlUpgrade = true;
    private boolean contextAllowsMl = true;
    private int lastDispatchError = FfxAbiLayouts.FFX_API_RETURN_OK;

    private UpscaleBackendType activeBackend = UpscaleBackendType.FSR3_1;
    private String providerVersion = "3.1";
    private List<Provider> providers = List.of();
    private int currentRenderW;
    private int currentRenderH;
    private int currentDisplayW;
    private int currentDisplayH;

    public FfxVulkanUpscaler(List<Path> nativeSearchDirs) {
        this.nativeSearchDirs = nativeSearchDirs == null ? List.of() : List.copyOf(nativeSearchDirs);
    }

    /** For tests: uses the given library instead of searching for one. */
    FfxVulkanUpscaler(FfxNativeBindings bindings) {
        this(List.of());
        this.bindings = bindings;
    }

    /** When false, the next context is pinned to FSR 3.1. */
    public void setAllowMlUpgrade(boolean allowMlUpgrade) {
        this.allowMlUpgrade = allowMlUpgrade;
    }

    /** False after the SDK refused to create a context for the current size. */
    public boolean isReady() {
        return contextCreated;
    }

    @Override
    public UpscaleBackendType backendType() {
        return activeBackend;
    }

    @Override
    public String providerName() {
        return activeBackend == UpscaleBackendType.FSR4_ML
                ? "AMD FidelityFX FSR 4 ML (" + providerVersion + ")"
                : "AMD FidelityFX FSR 3.1 (" + providerVersion + ")";
    }

    @Override
    public ProbeResult probe(VulkanDeviceHandles handles) {
        if (handles == null || !handles.isValid()) {
            return ProbeResult.unsupported(UpscaleBackendType.FSR3_1, "Vulkan device handles unavailable");
        }
        if (handles.moltenVk()) {
            return ProbeResult.unsupported(UpscaleBackendType.FSR3_1, "FidelityFX native DLL unsupported on MoltenVK");
        }
        if (this.bindings == null) {
            Optional<FfxNativeBindings> loaded = FfxNativeBindings.tryLoad(nativeSearchDirs);
            if (loaded.isEmpty()) {
                return ProbeResult.unsupported(UpscaleBackendType.FSR3_1,
                        "amd_fidelityfx_vk native library not found; using the built-in fallback");
            }
            this.bindings = loaded.get();
        }
        this.deviceHandles = handles;

        this.providers = queryProviders(handles);
        Optional<Provider> fsr4 = providers.stream().filter(p -> isFsr4Version(p.name())).findFirst();
        if (allowMlUpgrade && fsr4.isPresent()) {
            this.activeBackend = UpscaleBackendType.FSR4_ML;
            this.providerVersion = fsr4.get().name();
        } else {
            this.activeBackend = UpscaleBackendType.FSR3_1;
            this.providerVersion = newestFsr3().map(Provider::name).orElse("3.1");
        }
        LOGGER.info("AMD FSR loaded from {}; versions offered for {}: {}", bindings.loadedFrom(),
                handles.deviceName(), providers.stream().map(Provider::name).toList());

        return ProbeResult.supported(activeBackend, providerVersion,
                "Loaded " + bindings.loadedFrom() + " (" + providerName() + ")");
    }

    @Override
    public void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality) {
        if (bindings == null || deviceHandles == null || !deviceHandles.isValid()) {
            return;
        }
        if (contextCreated
                && renderWidth == currentRenderW && renderHeight == currentRenderH
                && displayWidth == currentDisplayW && displayHeight == currentDisplayH
                && contextAllowsMl == allowMlUpgrade) {
            return;
        }
        destroyContext();

        this.currentRenderW = renderWidth;
        this.currentRenderH = renderHeight;
        this.currentDisplayW = displayWidth;
        this.currentDisplayH = displayHeight;
        this.contextAllowsMl = allowMlUpgrade;
        this.lastDispatchError = FfxAbiLayouts.FFX_API_RETURN_OK;

        this.contextArena = Arena.ofShared();
        this.ffxContextSlot = contextArena.allocate(ValueLayout.ADDRESS);
        this.ffxContextSlot.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);

        MemorySegment backendDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC);
        MemorySegment versionDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE_VERSION);
        MemorySegment upscaleDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE);

        MemorySegment overrideDesc = MemorySegment.NULL;
        Optional<Provider> pinned = allowMlUpgrade ? Optional.empty() : newestFsr3();
        if (pinned.isPresent()) {
            overrideDesc = contextArena.allocate(FfxAbiLayouts.FFX_OVERRIDE_VERSION);
            FfxAbiLayouts.writeHeader(overrideDesc, FfxAbiLayouts.FFX_API_DESC_TYPE_OVERRIDE_VERSION, MemorySegment.NULL);
            overrideDesc.set(ValueLayout.JAVA_LONG, 16L, pinned.get().id());
        }
        FfxAbiLayouts.writeHeader(versionDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE_VERSION, overrideDesc);
        versionDesc.set(ValueLayout.JAVA_INT, 16L, FfxAbiLayouts.FFX_UPSCALER_VERSION);

        FfxAbiLayouts.writeHeader(backendDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK, versionDesc);
        FfxAbiLayouts.BACKEND_VK_DEVICE.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkDevice()));
        FfxAbiLayouts.BACKEND_VK_PHYS_DEVICE.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkPhysicalDevice()));
        FfxAbiLayouts.BACKEND_VK_PROC_ADDR.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkGetDeviceProcAddr()));

        // Minecraft renders display-ready sRGB colour into an 8-bit target, not linear HDR
        int flags = FfxAbiLayouts.FFX_UPSCALE_ENABLE_DEPTH_INVERTED
                | FfxAbiLayouts.FFX_UPSCALE_ENABLE_AUTO_EXPOSURE
                | FfxAbiLayouts.FFX_UPSCALE_ENABLE_NON_LINEAR_COLORSPACE;

        FfxAbiLayouts.writeHeader(upscaleDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE, backendDesc);
        MemorySegment messageCallback = MemorySegment.NULL;
        if (UpscaleConfig.showHudDiagnostics()) {
            flags |= FfxAbiLayouts.FFX_UPSCALE_ENABLE_DEBUG_CHECKING;
            messageCallback = FfxNativeBindings.messageCallback(FfxVulkanUpscaler::logSdkMessage, contextArena);
        }
        upscaleDesc.set(ValueLayout.JAVA_INT, 16L, flags);
        upscaleDesc.set(ValueLayout.JAVA_INT, 20L, renderWidth);
        upscaleDesc.set(ValueLayout.JAVA_INT, 24L, renderHeight);
        upscaleDesc.set(ValueLayout.JAVA_INT, 28L, displayWidth);
        upscaleDesc.set(ValueLayout.JAVA_INT, 32L, displayHeight);
        upscaleDesc.set(ValueLayout.ADDRESS, 40L, messageCallback);

        int rc = bindings.createContext(ffxContextSlot, upscaleDesc, MemorySegment.NULL);
        if (rc == FfxAbiLayouts.FFX_API_RETURN_ERROR_UNKNOWN_DESCTYPE
                || rc == FfxAbiLayouts.FFX_API_RETURN_NO_PROVIDER) {
            // Retry with legacy FSR 3.1.4 backend descriptor type without v4 version chain
            FfxAbiLayouts.writeHeader(backendDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK_DEPRECATED, MemorySegment.NULL);
            rc = bindings.createContext(ffxContextSlot, upscaleDesc, MemorySegment.NULL);
        }

        if (rc == FfxAbiLayouts.FFX_API_RETURN_OK) {
            this.contextCreated = true;
            refreshActiveProviderVersion();
            LOGGER.info("{} is active: {}x{} -> {}x{}", providerName(),
                    renderWidth, renderHeight, displayWidth, displayHeight);
        } else {
            LOGGER.error("AMD FSR refused to start for {}x{} -> {}x{}: {}",
                    renderWidth, renderHeight, displayWidth, displayHeight, describeError(rc));
            destroyContext();
        }
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (!contextCreated || inputs == null || !inputs.hasRequiredTargets()) {
            return DispatchMetrics.skipped(activeBackend);
        }
        long startNs = System.nanoTime();
        try (Arena frameArena = Arena.ofConfined()) {
            MemorySegment desc = frameArena.allocate(FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE);
            desc.fill((byte) 0);

            FfxAbiLayouts.writeHeader(desc, FfxAbiLayouts.FFX_API_DISPATCH_DESC_TYPE_UPSCALE, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 16L, MemorySegment.ofAddress(inputs.vkCommandBuffer()));

            FfxAbiLayouts.writeResource(desc.asSlice(24L, 48L), inputs.colorInput(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_GENERIC_READ, 0);
            FfxAbiLayouts.writeResource(desc.asSlice(72L, 48L), inputs.depthInput(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_GENERIC_READ, FfxAbiLayouts.FFX_API_RESOURCE_USAGE_DEPTHTARGET);
            FfxAbiLayouts.writeResource(desc.asSlice(120L, 48L), inputs.motionVectors(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_GENERIC_READ, 0);
            // GENERIC_READ and UNORDERED_ACCESS both mean VK_IMAGE_LAYOUT_GENERAL, the game's only layout
            // exposure @ 168L left zeroed (auto-exposure enabled)
            FfxAbiLayouts.writeResource(desc.asSlice(216L, 48L), inputs.reactiveMask(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_GENERIC_READ, 0);
            FfxAbiLayouts.writeResource(desc.asSlice(264L, 48L), inputs.transparencyAndComposition(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_GENERIC_READ, 0);
            FfxAbiLayouts.writeResource(desc.asSlice(312L, 48L), inputs.outputColor(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_UNORDERED_ACCESS, FfxAbiLayouts.FFX_API_RESOURCE_USAGE_UAV);

            desc.set(ValueLayout.JAVA_FLOAT, 360L, inputs.jitterOffsetX());
            desc.set(ValueLayout.JAVA_FLOAT, 364L, inputs.jitterOffsetY());
            desc.set(ValueLayout.JAVA_FLOAT, 368L, inputs.motionVectorScaleX());
            desc.set(ValueLayout.JAVA_FLOAT, 372L, inputs.motionVectorScaleY());
            desc.set(ValueLayout.JAVA_INT, 376L, inputs.renderWidth());
            desc.set(ValueLayout.JAVA_INT, 380L, inputs.renderHeight());
            desc.set(ValueLayout.JAVA_INT, 384L, inputs.displayWidth());
            desc.set(ValueLayout.JAVA_INT, 388L, inputs.displayHeight());

            desc.set(ValueLayout.JAVA_BOOLEAN, 392L, inputs.enableSharpening());
            desc.set(ValueLayout.JAVA_FLOAT, 396L, Math.max(0.0f, Math.min(1.0f, inputs.sharpness())));
            desc.set(ValueLayout.JAVA_FLOAT, 400L, Math.max(0.01f, inputs.frameTimeDeltaMs()));
            desc.set(ValueLayout.JAVA_FLOAT, 404L, inputs.preExposure() > 0.0f ? inputs.preExposure() : 1.0f);
            desc.set(ValueLayout.JAVA_BOOLEAN, 408L, inputs.cameraReset());
            desc.set(ValueLayout.JAVA_FLOAT, 412L, inputs.cameraNear());
            desc.set(ValueLayout.JAVA_FLOAT, 416L, inputs.cameraFar());
            desc.set(ValueLayout.JAVA_FLOAT, 420L, inputs.cameraFovYRadians());
            desc.set(ValueLayout.JAVA_FLOAT, 424L, 1.0f); // Minecraft: 1 block == 1 meter
            int dispatchFlags = inputs.hdrInput() ? 0 : FfxAbiLayouts.FFX_UPSCALE_FLAG_NON_LINEAR_COLOR_SRGB;
            desc.set(ValueLayout.JAVA_INT, 428L, dispatchFlags);

            int rc = bindings.dispatch(ffxContextSlot, desc);
            if (rc != lastDispatchError) {
                lastDispatchError = rc;
                if (rc != FfxAbiLayouts.FFX_API_RETURN_OK) {
                    LOGGER.error("{} failed to upscale a frame: {}", providerName(), describeError(rc));
                }
            }
            double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
            return new DispatchMetrics(rc == FfxAbiLayouts.FFX_API_RETURN_OK, elapsedMs, activeBackend);
        }
    }

    private Optional<Provider> newestFsr3() {
        return providers.stream()
                .filter(p -> !isFsr4Version(p.name()))
                .max(Comparator.comparing(Provider::name));
    }

    /** Asks the SDK which FSR versions it can run on this device. The list depends on GPU and driver. */
    private List<Provider> queryProviders(VulkanDeviceHandles handles) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment devCtx = arena.allocate(FfxAbiLayouts.VK_DEVICE_CONTEXT);
            devCtx.set(ValueLayout.ADDRESS, 0L, MemorySegment.ofAddress(handles.vkDevice()));
            devCtx.set(ValueLayout.ADDRESS, 8L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));
            devCtx.set(ValueLayout.ADDRESS, 16L, MemorySegment.ofAddress(handles.vkGetDeviceProcAddr()));

            MemorySegment countSeg = arena.allocate(ValueLayout.JAVA_LONG);
            MemorySegment query = arena.allocate(FfxAbiLayouts.FFX_QUERY_DESC_GET_VERSIONS);
            FfxAbiLayouts.writeHeader(query, FfxAbiLayouts.FFX_API_QUERY_DESC_TYPE_GET_VERSIONS, MemorySegment.NULL);
            query.set(ValueLayout.JAVA_LONG, 16L, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE);
            query.set(ValueLayout.ADDRESS, 24L, devCtx);
            query.set(ValueLayout.ADDRESS, 32L, countSeg);

            int rc = bindings.query(MemorySegment.NULL, query);
            long count = countSeg.get(ValueLayout.JAVA_LONG, 0L);
            if (rc != FfxAbiLayouts.FFX_API_RETURN_OK || count <= 0L) {
                LOGGER.warn("AMD FSR reported no usable version (count {}): {}", count, describeError(rc));
                return List.of();
            }
            MemorySegment ids = arena.allocate(MemoryLayout.sequenceLayout(count, ValueLayout.JAVA_LONG));
            MemorySegment names = arena.allocate(MemoryLayout.sequenceLayout(count, ValueLayout.ADDRESS));
            query.set(ValueLayout.ADDRESS, 40L, ids);
            query.set(ValueLayout.ADDRESS, 48L, names);
            rc = bindings.query(MemorySegment.NULL, query);
            if (rc != FfxAbiLayouts.FFX_API_RETURN_OK) {
                LOGGER.warn("AMD FSR version query failed: {}", describeError(rc));
                return List.of();
            }
            count = Math.min(count, countSeg.get(ValueLayout.JAVA_LONG, 0L));
            List<Provider> found = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                MemorySegment name = names.getAtIndex(ValueLayout.ADDRESS, i);
                if (!name.equals(MemorySegment.NULL)) {
                    found.add(new Provider(ids.getAtIndex(ValueLayout.JAVA_LONG, i),
                            name.reinterpret(256).getString(0L)));
                }
            }
            return List.copyOf(found);
        }
    }

    /** Complaints of the SDK about our input, each logged once. */
    private static void logSdkMessage(String message) {
        if (SDK_MESSAGES.size() < 30 && SDK_MESSAGES.add(message)) {
            LOGGER.warn("AMD FSR says: {}", message.strip());
        }
    }

    private static String describeError(int rc) {
        String name = switch (rc) {
            case FfxAbiLayouts.FFX_API_RETURN_OK -> "OK";
            case FfxAbiLayouts.FFX_API_RETURN_ERROR -> "general error";
            case FfxAbiLayouts.FFX_API_RETURN_ERROR_UNKNOWN_DESCTYPE -> "unknown descriptor type";
            case FfxAbiLayouts.FFX_API_RETURN_ERROR_RUNTIME_ERROR -> "runtime error in the driver or SDK";
            case FfxAbiLayouts.FFX_API_RETURN_NO_PROVIDER -> "no FSR version supports this GPU";
            case FfxAbiLayouts.FFX_API_RETURN_ERROR_MEMORY -> "out of memory";
            case FfxAbiLayouts.FFX_API_RETURN_ERROR_PARAMETER -> "invalid parameter";
            default -> "unexpected result";
        };
        return name + " (code " + rc + ")";
    }

    private void refreshActiveProviderVersion() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment query = arena.allocate(FfxAbiLayouts.FFX_QUERY_GET_PROVIDER_VERSION);
            FfxAbiLayouts.writeHeader(query, FfxAbiLayouts.FFX_API_QUERY_DESC_TYPE_GET_PROVIDER_VERSION, MemorySegment.NULL);
            query.set(ValueLayout.JAVA_LONG, 16L, 0L);
            query.set(ValueLayout.ADDRESS, 24L, MemorySegment.NULL);
            if (bindings.query(ffxContextSlot, query) == FfxAbiLayouts.FFX_API_RETURN_OK) {
                MemorySegment namePtr = query.get(ValueLayout.ADDRESS, 24L);
                if (namePtr != null && !namePtr.equals(MemorySegment.NULL)) {
                    String name = namePtr.reinterpret(256).getString(0L);
                    if (!name.isEmpty()) {
                        this.providerVersion = name;
                        this.activeBackend = isFsr4Version(name)
                                ? UpscaleBackendType.FSR4_ML
                                : UpscaleBackendType.FSR3_1;
                    }
                }
            }
        }
    }

    /** Detects FSR 4 ML provider version strings (e.g. "4.0.0", "4.1.2", "FSR 4.0 ML"). */
    public static boolean isFsr4Version(String versionName) {
        if (versionName == null || versionName.isBlank()) {
            return false;
        }
        String trimmed = versionName.trim();
        return trimmed.startsWith("4.")
                || trimmed.contains("FSR 4")
                || trimmed.contains("FSR4");
    }

    /** The GPU may still be working with the context, so its destruction waits for the frames in flight. */
    private void destroyContext() {
        MemorySegment slot = ffxContextSlot;
        Arena arena = contextArena;
        boolean created = contextCreated;
        contextCreated = false;
        ffxContextSlot = null;
        contextArena = null;
        if (arena == null) {
            return;
        }
        FfxNativeBindings library = bindings;
        VulkanRuntime.releaseAfterUse(() -> {
            if (created) {
                int rc = library.destroyContext(slot, MemorySegment.NULL);
                if (rc != FfxAbiLayouts.FFX_API_RETURN_OK) {
                    LOGGER.warn("AMD FSR context was not destroyed cleanly: {}", describeError(rc));
                }
            }
            arena.close();
        });
    }

    @Override
    public void close() {
        destroyContext();
        bindings = null;
    }
}
