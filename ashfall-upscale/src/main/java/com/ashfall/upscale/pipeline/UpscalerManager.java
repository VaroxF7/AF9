package com.ashfall.upscale.pipeline;

import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.dlss.DlssVulkanUpscaler;
import com.ashfall.upscale.dlss.StreamlineVulkanBootstrap;
import com.ashfall.upscale.fsr.FfxNativeInstaller;
import com.ashfall.upscale.fsr.FfxVulkanUpscaler;
import com.ashfall.upscale.fsr.PureVulkanFsrFallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/**
 * Central Ashfall Upscaler coordinator owning HAL backend probing, automatic backend selection
 * (NVIDIA DLSS SR / AMD FSR 4 ML / AMD FSR 3.1 / Pure Vulkan Fallback), World-vs-UI resolution
 * split, Halton jitter lifecycle, Ashfall-LOD depth handoff, entity velocity tracking, and
 * rolling GPU dispatch telemetry for F3/HUD overlays.
 */
public final class UpscalerManager implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");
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
    private volatile boolean reconfigurePending = false;
    private String statusNote = "";
    private double smoothedDispatchMs = 0.0;
    private static final int MAX_FAILED_FRAMES = 30;
    private int failedFrames = 0;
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
                    List<Path> searchDirs = defaultNativeSearchDirs();
                    if (FfxNativeInstaller.isSupportedPlatform()) {
                        FfxNativeInstaller.install(searchDirs.getFirst());
                    }
                    inst = new UpscalerManager(searchDirs);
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
    public synchronized void onVulkanDeviceCreated(VulkanDeviceHandles handles) {
        this.deviceHandles = handles;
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
        this.statusNote = ffxSupported ? "" : ffxProbe.reason();
        for (IVulkanUpscaler.ProbeResult probe : List.of(dlssProbe, ffxProbe, fallbackProbe)) {
            LOGGER.info("{}: {} ({})", probe.detectedBackend().label(),
                    probe.supported() ? "available" : "not available", probe.reason());
        }
    }

    /**
     * Re-reads the config at the start of the next frame. Config events arrive on other threads, where
     * graphics resources must not be touched.
     */
    public void requestReconfigure() {
        this.reconfigurePending = true;
    }

    /**
     * Selects the active HAL backend according to {@link UpscaleConfig#backendPreference()}
     * and probed hardware capabilities.
     */
    public synchronized void selectActiveBackend() {
        ffxUpscaler.setAllowMlUpgrade(UpscaleConfig.fsrAllowMlUpgrade());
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
            if (activeUpscaler == ffxUpscaler && !ffxUpscaler.isReady() && fallbackSupported) {
                useFallback("AMD FSR could not start, see the log");
                return;
            }
            this.activeBackendType = activeUpscaler.backendType();
            if (changed) {
                this.pendingCameraReset = true;
            }
        } else {
            this.activeBackendType = UpscaleBackendType.DISABLED;
            this.smoothedDispatchMs = 0.0;
            lodDepthBridge.clearRenderTargetOverride();
        }
    }

    /** Replaces a backend that does not work on this machine with the built-in one until the next restart. */
    private void useFallback(String reason) {
        LOGGER.warn("{}; using {} instead", reason, fallbackUpscaler.providerName());
        this.statusNote = reason;
        if (activeUpscaler == ffxUpscaler) {
            this.ffxSupported = false;
        } else if (activeUpscaler == dlssUpscaler) {
            this.dlssSupported = false;
        }
        selectActiveBackend();
    }

    /**
     * Called at the start of {@code GameRenderer#renderLevel()} before world projection setup.
     *
     * @param jitterAllowed false when something else (a shader pack) already does temporal anti-aliasing
     */
    public void beginWorldPass(int displayWidth, int displayHeight, boolean jitterAllowed) {
        if (reconfigurePending) {
            reconfigurePending = false;
            selectActiveBackend();
        }
        if (displayWidth > 0 && displayHeight > 0
                && (displayWidth != splitState.displayWidth() || displayHeight != splitState.displayHeight())) {
            onWindowResize(displayWidth, displayHeight);
        }
        boolean temporal = activeUpscaler != null && activeBackendType.requiresTemporalInputs();
        haltonJitter.advanceFrame(splitState.renderWidth(), splitState.displayWidth(), temporal && jitterAllowed);
        splitState.beginWorldPass(haltonJitter, lodDepthBridge);
    }

    /**
     * Called after world + Ashfall-LOD rendering finishes and BEFORE 3D hand / native UI rendering.
     * Records the active upscaler into the command buffer of {@code inputs}.
     */
    public IVulkanUpscaler.DispatchMetrics endWorldPassAndUpscale(UpscaleFrameInputs inputs) {
        splitState.beginUpscalePass(haltonJitter);
        IVulkanUpscaler upscaler = this.activeUpscaler;
        if (upscaler == null || !splitState.isUpscalingEnabled() || inputs == null) {
            return IVulkanUpscaler.DispatchMetrics.skipped(activeBackendType);
        }
        IVulkanUpscaler.DispatchMetrics metrics = upscaler.dispatch(inputs);
        if (metrics.executed()) {
            this.pendingCameraReset = false;
            this.failedFrames = 0;
            this.dispatchedFrames++;
            this.activeBackendType = metrics.activeBackend();
        } else if (++failedFrames >= MAX_FAILED_FRAMES && upscaler != fallbackUpscaler && fallbackSupported) {
            this.failedFrames = 0;
            useFallback(upscaler.providerName() + " failed " + MAX_FAILED_FRAMES + " frames in a row");
        }
        return metrics;
    }

    /** GPU time of the upscaling commands, measured with timestamps a few frames ago. */
    public void recordGpuTime(double milliseconds) {
        this.smoothedDispatchMs = smoothedDispatchMs == 0.0
                ? milliseconds
                : smoothedDispatchMs * 0.9 + milliseconds * 0.1;
    }

    public boolean isCameraResetPending() {
        return pendingCameraReset;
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
                entityVelocityTracker.trackedCount(),
                activeUpscaler == fallbackUpscaler
                        && UpscaleConfig.backendPreference() != UpscaleConfig.BackendPreference.FALLBACK ? statusNote : ""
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
            int trackedEntities,
            String note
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
