package com.ashfall.upscale.fsr;

import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Phase A AMD FidelityFX SDK 2.x Vulkan upscaler using pure Java 25 FFM.
 *
 * <p>Supports automatic driver-side upgrade from FSR 3.1 to FSR 4 ML on RDNA 4 GPUs
 * (e.g. AMD Radeon RX 9070 XT) via the signed {@code amd_fidelityfx_vk.dll} provider mechanism,
 * while operating universally on all Vulkan 1.2 GPUs with FSR 3.1.
 */
public final class FfxVulkanUpscaler implements IVulkanUpscaler {

    private final List<Path> nativeSearchDirs;
    private FfxNativeBindings bindings;
    private VulkanDeviceHandles deviceHandles;
    private Arena contextArena;
    private MemorySegment ffxContextSlot;
    private boolean contextCreated = false;
    private boolean allowMlUpgrade = true;

    private UpscaleBackendType activeBackend = UpscaleBackendType.FSR3_1;
    private String providerVersion = "3.1";
    private int currentRenderW;
    private int currentRenderH;
    private int currentDisplayW;
    private int currentDisplayH;
    private UpscaleQuality currentQuality = UpscaleQuality.QUALITY;

    public FfxVulkanUpscaler(List<Path> nativeSearchDirs) {
        this.nativeSearchDirs = nativeSearchDirs == null ? List.of() : List.copyOf(nativeSearchDirs);
    }

    public void setAllowMlUpgrade(boolean allowMlUpgrade) {
        this.allowMlUpgrade = allowMlUpgrade;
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
                        "amd_fidelityfx_vk native library not found; use PureVulkanFsrFallback");
            }
            this.bindings = loaded.get();
        }
        this.deviceHandles = handles;

        // Query available FSR provider versions (detects FSR 4 ML driver override on RDNA 4)
        String detectedVer = queryBestProviderVersion(handles);
        this.providerVersion = detectedVer;
        this.activeBackend = (allowMlUpgrade && isFsr4Version(detectedVer))
                ? UpscaleBackendType.FSR4_ML
                : UpscaleBackendType.FSR3_1;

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
                && quality == currentQuality) {
            return;
        }
        destroyContext();

        this.currentRenderW = renderWidth;
        this.currentRenderH = renderHeight;
        this.currentDisplayW = displayWidth;
        this.currentDisplayH = displayHeight;
        this.currentQuality = quality;

        this.contextArena = Arena.ofShared();
        this.ffxContextSlot = contextArena.allocate(ValueLayout.ADDRESS);
        this.ffxContextSlot.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);

        MemorySegment backendDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_BACKEND_VK_DESC);
        MemorySegment versionDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE_VERSION);
        MemorySegment upscaleDesc = contextArena.allocate(FfxAbiLayouts.FFX_CREATE_CONTEXT_DESC_UPSCALE);

        FfxAbiLayouts.writeHeader(versionDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE_VERSION, MemorySegment.NULL);
        versionDesc.set(ValueLayout.JAVA_INT, 16L, FfxAbiLayouts.FFX_UPSCALER_VERSION);

        FfxAbiLayouts.writeHeader(backendDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK, versionDesc);
        FfxAbiLayouts.BACKEND_VK_DEVICE.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkDevice()));
        FfxAbiLayouts.BACKEND_VK_PHYS_DEVICE.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkPhysicalDevice()));
        FfxAbiLayouts.BACKEND_VK_PROC_ADDR.set(backendDesc, 0L, MemorySegment.ofAddress(deviceHandles.vkGetDeviceProcAddr()));

        int flags = FfxAbiLayouts.FFX_UPSCALE_ENABLE_DEPTH_INVERTED
                | FfxAbiLayouts.FFX_UPSCALE_ENABLE_AUTO_EXPOSURE
                | FfxAbiLayouts.FFX_UPSCALE_ENABLE_HIGH_DYNAMIC_RANGE;

        FfxAbiLayouts.writeHeader(upscaleDesc, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE, backendDesc);
        upscaleDesc.set(ValueLayout.JAVA_INT, 16L, flags);
        upscaleDesc.set(ValueLayout.JAVA_INT, 20L, renderWidth);
        upscaleDesc.set(ValueLayout.JAVA_INT, 24L, renderHeight);
        upscaleDesc.set(ValueLayout.JAVA_INT, 28L, displayWidth);
        upscaleDesc.set(ValueLayout.JAVA_INT, 32L, displayHeight);
        upscaleDesc.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);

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
        } else {
            destroyContext();
        }
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (!contextCreated || bindings == null || inputs == null || !inputs.hasRequiredTargets()) {
            return DispatchMetrics.skipped(activeBackend);
        }
        long startNs = System.nanoTime();
        try (Arena frameArena = Arena.ofConfined()) {
            MemorySegment desc = frameArena.allocate(FfxAbiLayouts.FFX_DISPATCH_DESC_UPSCALE);
            desc.fill((byte) 0);

            FfxAbiLayouts.writeHeader(desc, FfxAbiLayouts.FFX_API_DISPATCH_DESC_TYPE_UPSCALE, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 16L, MemorySegment.ofAddress(inputs.vkCommandBuffer()));

            FfxAbiLayouts.writeResource(desc.asSlice(24L, 48L), inputs.colorInput(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ, 0);
            FfxAbiLayouts.writeResource(desc.asSlice(72L, 48L), inputs.depthInput(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ, FfxAbiLayouts.FFX_API_RESOURCE_USAGE_DEPTHTARGET);
            FfxAbiLayouts.writeResource(desc.asSlice(120L, 48L), inputs.motionVectors(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ, 0);
            // exposure @ 168L left zeroed (auto-exposure enabled)
            FfxAbiLayouts.writeResource(desc.asSlice(216L, 48L), inputs.reactiveMask(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ, 0);
            FfxAbiLayouts.writeResource(desc.asSlice(264L, 48L), inputs.transparencyAndComposition(),
                    FfxAbiLayouts.FFX_API_RESOURCE_STATE_PIXEL_COMPUTE_READ, 0);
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
            desc.set(ValueLayout.JAVA_FLOAT, 412L, inputs.reverseZ() ? inputs.cameraFar() : inputs.cameraNear());
            desc.set(ValueLayout.JAVA_FLOAT, 416L, inputs.reverseZ() ? inputs.cameraNear() : inputs.cameraFar());
            desc.set(ValueLayout.JAVA_FLOAT, 420L, inputs.cameraFovYRadians());
            desc.set(ValueLayout.JAVA_FLOAT, 424L, 1.0f); // Minecraft: 1 block == 1 meter
            int dispatchFlags = inputs.hdrInput() ? 0 : FfxAbiLayouts.FFX_UPSCALE_FLAG_NON_LINEAR_COLOR_SRGB;
            desc.set(ValueLayout.JAVA_INT, 428L, dispatchFlags);

            int rc = bindings.dispatch(ffxContextSlot, desc);
            double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
            return new DispatchMetrics(rc == FfxAbiLayouts.FFX_API_RETURN_OK, elapsedMs, activeBackend);
        }
    }

    private String queryBestProviderVersion(VulkanDeviceHandles handles) {
        if (bindings == null) {
            return "3.1";
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment devCtx = arena.allocate(FfxAbiLayouts.VK_DEVICE_CONTEXT);
            devCtx.set(ValueLayout.ADDRESS, 0L, MemorySegment.ofAddress(handles.vkDevice()));
            devCtx.set(ValueLayout.ADDRESS, 8L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));
            devCtx.set(ValueLayout.ADDRESS, 16L, MemorySegment.ofAddress(handles.vkGetDeviceProcAddr()));

            MemorySegment countSeg = arena.allocate(ValueLayout.JAVA_LONG);
            countSeg.set(ValueLayout.JAVA_LONG, 0L, 0L);

            MemorySegment query = arena.allocate(FfxAbiLayouts.FFX_QUERY_DESC_GET_VERSIONS);
            FfxAbiLayouts.writeHeader(query, FfxAbiLayouts.FFX_API_QUERY_DESC_TYPE_GET_VERSIONS, MemorySegment.NULL);
            query.set(ValueLayout.JAVA_LONG, 16L, FfxAbiLayouts.FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE);
            query.set(ValueLayout.ADDRESS, 24L, devCtx);
            query.set(ValueLayout.ADDRESS, 32L, countSeg);
            query.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);
            query.set(ValueLayout.ADDRESS, 48L, MemorySegment.NULL);

            if (bindings.query(MemorySegment.NULL, query) != FfxAbiLayouts.FFX_API_RETURN_OK) {
                return "3.1";
            }
            long count = Math.min(countSeg.get(ValueLayout.JAVA_LONG, 0L), 32L);
            if (count <= 0L) {
                return "3.1";
            }
            MemorySegment ids = arena.allocate(MemoryLayout.sequenceLayout(count, ValueLayout.JAVA_LONG));
            MemorySegment names = arena.allocate(MemoryLayout.sequenceLayout(count, ValueLayout.ADDRESS));
            query.set(ValueLayout.ADDRESS, 40L, ids);
            query.set(ValueLayout.ADDRESS, 48L, names);
            if (bindings.query(MemorySegment.NULL, query) != FfxAbiLayouts.FFX_API_RETURN_OK) {
                return "3.1";
            }
            String best = "3.1";
            for (int i = 0; i < count; i++) {
                MemorySegment namePtr = names.getAtIndex(ValueLayout.ADDRESS, i);
                if (namePtr != null && !namePtr.equals(MemorySegment.NULL)) {
                    String name = namePtr.reinterpret(256).getString(0L);
                    if (isFsr4Version(name)) {
                        return name;
                    }
                    best = name;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return "3.1";
        }
    }

    private void refreshActiveProviderVersion() {
        if (!contextCreated || bindings == null) {
            return;
        }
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
                        this.activeBackend = (allowMlUpgrade && isFsr4Version(name))
                                ? UpscaleBackendType.FSR4_ML
                                : UpscaleBackendType.FSR3_1;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Keep previously probed version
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
                || trimmed.contains("FSR4")
                || trimmed.contains("4.0")
                || trimmed.contains("4.1");
    }

    private void destroyContext() {
        if (contextCreated && bindings != null && ffxContextSlot != null) {
            try {
                bindings.destroyContext(ffxContextSlot, MemorySegment.NULL);
            } catch (Throwable ignored) {
            }
        }
        contextCreated = false;
        ffxContextSlot = null;
        if (contextArena != null && contextArena.scope().isAlive()) {
            contextArena.close();
        }
        contextArena = null;
    }

    @Override
    public void close() {
        destroyContext();
        if (bindings != null) {
            bindings.close();
            bindings = null;
        }
    }
}
