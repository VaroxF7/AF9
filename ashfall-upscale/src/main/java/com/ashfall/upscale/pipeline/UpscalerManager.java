package com.ashfall.upscale.pipeline;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.dlss.DlssVulkanUpscaler;
import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.ashfall.upscale.fsr.FfxVulkanUpscaler;
import com.ashfall.upscale.fsr.PureVulkanFsrFallback;
import org.lwjgl.vulkan.VkDevice;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Central Ashfall Upscaler coordinator owning HAL backend probing, automatic backend selection
 * (NVIDIA DLSS SR / AMD FSR 4 ML / AMD FSR 3.1 / Pure Vulkan Fallback), World-vs-UI resolution
 * split, Halton jitter lifecycle, Ashfall-LOD depth handoff, entity velocity tracking, and
 * rolling GPU dispatch telemetry for F3/HUD overlays.
 */
public final class UpscalerManager implements AutoCloseable {

    private static volatile UpscalerManager INSTANCE;

    private final HaltonJitter haltonJitter = new HaltonJitter();
    private final ResolutionSplitState splitState = new ResolutionSplitState();
    private final LodDepthBridge lodDepthBridge = new LodDepthBridge();
    private final EntityVelocityTracker entityVelocityTracker = new EntityVelocityTracker();

    private final FfxVulkanUpscaler ffxUpscaler;
    private final DlssVulkanUpscaler dlssUpscaler;
    private final PureVulkanFsrFallback fallbackUpscaler;

    private VulkanDeviceHandles deviceHandles;
    private IVulkanUpscaler activeUpscaler;
    private UpscaleBackendType activeBackendType = UpscaleBackendType.DISABLED;
    private boolean dlssSupported = false;
    private boolean ffxSupported = false;
    private boolean fallbackSupported = false;

    private boolean pendingCameraReset = true;
    private double smoothedDispatchMs = 0.0;
    private double lastDispatchMs = 0.0;
    private long dispatchedFrames = 0L;

    public UpscalerManager(List<Path> nativeSearchDirs) {
        this.ffxUpscaler = new FfxVulkanUpscaler(nativeSearchDirs);
        this.dlssUpscaler = new DlssVulkanUpscaler(nativeSearchDirs);
        this.fallbackUpscaler = new PureVulkanFsrFallback();
    }

    public static UpscalerManager get() {
        UpscalerManager inst = INSTANCE;
        if (inst == null) {
            synchronized (UpscalerManager.class) {
                inst = INSTANCE;
                if (inst == null) {
                    inst = new UpscalerManager(defaultNativeSearchDirs());
                    INSTANCE = inst;
                }
            }
        }
        return inst;
    }

    public static List<Path> defaultNativeSearchDirs() {
        Path cwd = Path.of("").toAbsolutePath();
        return List.of(
                cwd.resolve("ashfall_upscale").resolve("natives"),
                cwd.resolve("natives"),
                cwd.resolve("mods"),
                cwd
        );
    }

    /**
     * Called from Blaze3D {@code VulkanBackendMixin} immediately after Vulkan device creation.
     */
    public synchronized void onVulkanDeviceCreated(VulkanDeviceHandles handles, VkDevice lwjglDevice) {
        this.deviceHandles = handles;
        if (lwjglDevice != null) {
            fallbackUpscaler.attachLwjglDevice(lwjglDevice);
        }
        probeAllBackends();
        selectActiveBackend();
    }

    public synchronized void probeAllBackends() {
        ffxUpscaler.setAllowMlUpgrade(UpscaleConfig.fsrAllowMlUpgrade());
        IVulkanUpscaler.ProbeResult dlssProbe = dlssUpscaler.probe(deviceHandles);
        IVulkanUpscaler.ProbeResult ffxProbe = ffxUpscaler.probe(deviceHandles);
        IVulkanUpscaler.ProbeResult fallbackProbe = fallbackUpscaler.probe(deviceHandles);

        this.dlssSupported = dlssProbe.supported();
        this.ffxSupported = ffxProbe.supported();
        this.fallbackSupported = fallbackProbe.supported();
    }

    /**
     * Selects the active HAL backend according to {@link UpscaleConfig#backendPreference()}
     * and probed hardware capabilities.
     */
    public synchronized void selectActiveBackend() {
        UpscaleConfig.BackendPreference pref = UpscaleConfig.backendPreference();
        IVulkanUpscaler chosen = switch (pref) {
            case OFF -> null;
            case DLSS -> dlssSupported ? dlssUpscaler : selectFallbackChain();
            case FSR -> ffxSupported ? ffxUpscaler : (fallbackSupported ? fallbackUpscaler : null);
            case FALLBACK -> fallbackSupported ? fallbackUpscaler : null;
            case AUTO -> selectAutoBackend();
        };

        if (chosen != this.activeUpscaler) {
            this.activeUpscaler = chosen;
            this.pendingCameraReset = true;
            this.haltonJitter.reset();
        }
        this.activeBackendType = chosen == null ? UpscaleBackendType.DISABLED : chosen.backendType();

        if (splitState.displayWidth() > 0 && splitState.displayHeight() > 0) {
            onWindowResize(splitState.displayWidth(), splitState.displayHeight());
        }
    }

    private IVulkanUpscaler selectAutoBackend() {
        // NVIDIA RTX GPUs: prefer Streamline DLSS SR when present; otherwise FFX FSR 3.1 -> Fallback
        if (deviceHandles != null && deviceHandles.isNvidia() && dlssSupported) {
            return dlssUpscaler;
        }
        // AMD (including RX 9070 XT FSR 4 ML) & universal Vulkan GPUs: prefer FFX SDK 2.x -> Fallback
        if (ffxSupported) {
            return ffxUpscaler;
        }
        if (dlssSupported) {
            return dlssUpscaler;
        }
        return fallbackSupported ? fallbackUpscaler : null;
    }

    private IVulkanUpscaler selectFallbackChain() {
        if (ffxSupported) {
            return ffxUpscaler;
        }
        return fallbackSupported ? fallbackUpscaler : null;
    }

    /**
     * Updates World-vs-UI split dimensions and resizes the active upscaler context.
     */
    public synchronized void onWindowResize(int displayWidth, int displayHeight) {
        if (displayWidth <= 0 || displayHeight <= 0) {
            return;
        }
        boolean enabled = activeUpscaler != null && UpscaleConfig.backendPreference() != UpscaleConfig.BackendPreference.OFF;
        UpscaleQuality quality = UpscaleConfig.qualityPreset();
        boolean changed = splitState.updateDimensions(displayWidth, displayHeight, quality, enabled);

        if (enabled) {
            activeUpscaler.resize(splitState.renderWidth(), splitState.renderHeight(),
                    displayWidth, displayHeight, quality);
            this.activeBackendType = activeUpscaler.backendType();
            if (changed) {
                this.pendingCameraReset = true;
            }
        } else {
            this.activeBackendType = UpscaleBackendType.DISABLED;
            lodDepthBridge.clearRenderTargetOverride();
        }
    }

    /**
     * Called at the start of {@code GameRenderer#renderLevel()} before world projection setup.
     */
    public void beginWorldPass(int displayWidth, int displayHeight) {
        if (displayWidth > 0 && displayHeight > 0
                && (displayWidth != splitState.displayWidth() || displayHeight != splitState.displayHeight())) {
            onWindowResize(displayWidth, displayHeight);
        }
        boolean temporal = activeUpscaler != null && activeBackendType.requiresTemporalInputs();
        haltonJitter.advanceFrame(splitState.renderWidth(), splitState.displayWidth(), temporal);
        entityVelocityTracker.beginFrame(haltonJitter.frameIndex());
        splitState.beginWorldPass(haltonJitter, lodDepthBridge);
    }

    /**
     * Called after world + Ashfall-LOD rendering finishes and BEFORE 3D hand / native UI rendering.
     * Captures fused Vanilla+LOD Reverse-Z depth when available and dispatches the active upscaler.
     */
    public IVulkanUpscaler.DispatchMetrics endWorldPassAndUpscale(UpscaleFrameInputs baseInputs) {
        splitState.beginUpscalePass(haltonJitter);
        IVulkanUpscaler upscaler = this.activeUpscaler;
        if (upscaler == null || !splitState.isUpscalingEnabled() || baseInputs == null) {
            return IVulkanUpscaler.DispatchMetrics.skipped(activeBackendType);
        }

        UpscaleFrameInputs resolved = enrichWithLodDepth(baseInputs);
        IVulkanUpscaler.DispatchMetrics metrics = upscaler.dispatch(resolved);
        this.pendingCameraReset = false;
        if (metrics.executed()) {
            this.lastDispatchMs = metrics.gpuDispatchMs();
            this.smoothedDispatchMs = dispatchedFrames == 0L
                    ? metrics.gpuDispatchMs()
                    : (this.smoothedDispatchMs * 0.9 + metrics.gpuDispatchMs() * 0.1);
            this.dispatchedFrames++;
            this.activeBackendType = metrics.activeBackend();
        }
        return metrics;
    }

    private UpscaleFrameInputs enrichWithLodDepth(UpscaleFrameInputs base) {
        Optional<LodDepthBridge.LodDepthSnapshot> optSnap = lodDepthBridge.captureFrameDepth();
        if (optSnap.isEmpty()) {
            return base;
        }
        LodDepthBridge.LodDepthSnapshot snap = optSnap.get();
        VulkanImageRef depth = snap.hasFusedDepth()
                ? new VulkanImageRef(
                snap.fusedDepthVkImage(), snap.fusedDepthVkImageView(), 0L,
                snap.depthVkFormat(), snap.depthVkImageLayout(),
                snap.width(), snap.height(), 1, 1, 0, 0)
                : base.depthInput();
        VulkanImageRef reactive = (base.reactiveMask() == null || !base.reactiveMask().isPresent()) && snap.hasLodReactiveMask()
                ? new VulkanImageRef(
                snap.lodReactiveMaskVkImage(), snap.lodReactiveMaskVkImageView(), 0L,
                9 /* VK_FORMAT_R8_UNORM */, snap.depthVkImageLayout(),
                snap.width(), snap.height(), 1, 1, 0, 0)
                : base.reactiveMask();

        return new UpscaleFrameInputs(
                base.vkCommandBuffer(),
                base.colorInput(),
                depth,
                base.motionVectors(),
                reactive,
                base.transparencyAndComposition(),
                base.outputColor(),
                base.renderWidth(),
                base.renderHeight(),
                base.displayWidth(),
                base.displayHeight(),
                base.jitterOffsetX(),
                base.jitterOffsetY(),
                base.motionVectorScaleX(),
                base.motionVectorScaleY(),
                base.frameTimeDeltaMs(),
                base.preExposure(),
                snap.nearPlane() > 0.0f ? snap.nearPlane() : base.cameraNear(),
                snap.farPlane() > 0.0f ? snap.farPlane() : base.cameraFar(),
                base.cameraFovYRadians(),
                snap.reverseZ(),
                base.hdrInput(),
                base.cameraReset() || pendingCameraReset,
                base.enableSharpening(),
                base.sharpness(),
                snap.currViewProj() != null ? snap.currViewProj() : base.currViewProj(),
                snap.currInvViewProj() != null ? snap.currInvViewProj() : base.currInvViewProj(),
                snap.prevViewProj() != null ? snap.prevViewProj() : base.prevViewProj(),
                base.cameraPos(),
                base.cameraUp(),
                base.cameraRight(),
                base.cameraFwd(),
                snap.frameIndex() > 0 ? snap.frameIndex() : base.frameIndex()
        );
    }

    public void beginHandPass() {
        splitState.beginNativeUiPass(haltonJitter, true);
    }

    public void beginGuiPass() {
        splitState.beginNativeUiPass(haltonJitter, false);
    }

    public void endFrame() {
        splitState.endFrame(haltonJitter);
    }

    public void requestCameraReset() {
        this.pendingCameraReset = true;
    }

    public boolean isDlssVisible() {
        return dlssSupported
                || StreamlineVulkanBootstrap.get().isDlssVisibleOnCurrentGpu()
                || (deviceHandles != null && deviceHandles.isNvidia());
    }

    public boolean isFfxSupported() {
        return ffxSupported;
    }

    public boolean isFallbackSupported() {
        return fallbackSupported;
    }

    public UpscaleBackendType activeBackendType() {
        return activeBackendType;
    }

    public String activeProviderName() {
        return activeUpscaler != null ? activeUpscaler.providerName() : UpscaleBackendType.DISABLED.label();
    }

    public HaltonJitter haltonJitter() {
        return haltonJitter;
    }

    public ResolutionSplitState splitState() {
        return splitState;
    }

    public LodDepthBridge lodDepthBridge() {
        return lodDepthBridge;
    }

    public EntityVelocityTracker entityVelocityTracker() {
        return entityVelocityTracker;
    }

    public double smoothedDispatchMs() {
        return smoothedDispatchMs;
    }

    public double lastDispatchMs() {
        return lastDispatchMs;
    }

    public long dispatchedFrames() {
        return dispatchedFrames;
    }

    public DiagnosticsSnapshot diagnosticsSnapshot() {
        return new DiagnosticsSnapshot(
                activeBackendType,
                activeProviderName(),
                splitState.quality(),
                splitState.renderWidth(),
                splitState.renderHeight(),
                splitState.displayWidth(),
                splitState.displayHeight(),
                haltonJitter.phaseCount(),
                smoothedDispatchMs,
                lodDepthBridge.isAvailable(),
                entityVelocityTracker.trackedCount()
        );
    }

    public record DiagnosticsSnapshot(
            UpscaleBackendType backend,
            String providerName,
            UpscaleQuality quality,
            int renderWidth,
            int renderHeight,
            int displayWidth,
            int displayHeight,
            int jitterPhaseCount,
            double dispatchMs,
            boolean lodDepthLinked,
            int trackedEntities
    ) {
        public String formatSummaryLine() {
            return String.format(
                    "Ashfall Upscale: %s | %dx%d -> %dx%d (%d%%) | %.2f ms",
                    backend.label(),
                    renderWidth, renderHeight,
                    displayWidth, displayHeight,
                    quality.renderScalePercent(),
                    dispatchMs
            );
        }
    }

    @Override
    public synchronized void close() {
        lodDepthBridge.clearRenderTargetOverride();
        ffxUpscaler.close();
        dlssUpscaler.close();
        fallbackUpscaler.close();
        StreamlineVulkanBootstrap.get().shutdown();
        activeUpscaler = null;
        activeBackendType = UpscaleBackendType.DISABLED;
    }
}
