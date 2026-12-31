package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;

import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * NVIDIA DLSS Super Resolution and DLAA through Streamline, with manual Vulkan hooking.
 * Only runs on NVIDIA RTX cards; {@link StreamlineVulkanBootstrap} owns the process-wide setup.
 */
public final class DlssVulkanUpscaler implements IVulkanUpscaler {

    private static final Logger LOGGER = LoggerFactory.getLogger("AshfallUpscale/DLSS");
    private static final int PRIMARY_VIEWPORT_ID = 0;

    private final StreamlineVulkanBootstrap bootstrap;
    private StreamlineNativeBindings bindings;

    private boolean optionsConfigured = false;
    private boolean optionsHdr;
    private boolean failureLogged = false;
    private UpscaleQuality currentQuality = UpscaleQuality.QUALITY;
    private int currentDisplayW;
    private int currentDisplayH;
    private UpscaleBackendType activeBackend = UpscaleBackendType.DLSS_SR;

    /** The folders are already searched when the Vulkan instance is created, see {@link StreamlineVulkanBootstrap}. */
    public DlssVulkanUpscaler(List<Path> nativeSearchDirs) {
        this(StreamlineVulkanBootstrap.get());
    }

    DlssVulkanUpscaler(StreamlineVulkanBootstrap bootstrap) {
        this.bootstrap = bootstrap;
    }

    @Override
    public UpscaleBackendType backendType() {
        return activeBackend;
    }

    @Override
    public String providerName() {
        return activeBackend == UpscaleBackendType.DLSS_DLAA
                ? "NVIDIA Streamline DLAA (Transformer Preset K)"
                : "NVIDIA Streamline DLSS Super Resolution";
    }

    @Override
    public ProbeResult probe(VulkanDeviceHandles handles) {
        if (handles == null || !handles.isValid()) {
            return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR, "Vulkan device handles unavailable");
        }
        if (!handles.isNvidia() || handles.moltenVk()) {
            return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR,
                    "DLSS hidden on non-NVIDIA GPU (" + handles.deviceName() + ")");
        }
        String problem = bootstrap.attachDevice(handles);
        if (!problem.isEmpty()) {
            LOGGER.info("DLSS unavailable on {}: {}", handles.deviceName(), problem);
            return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR, problem);
        }
        this.bindings = bootstrap.bindings();
        return ProbeResult.supported(UpscaleBackendType.DLSS_SR, "SL 2.14 / DLSS",
                "NVIDIA Streamline Manual Vulkan Hooking active");
    }

    @Override
    public void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality) {
        UpscaleQuality q = quality == null ? UpscaleQuality.QUALITY : quality;
        if (displayWidth == currentDisplayW && displayHeight == currentDisplayH && q == currentQuality) {
            return;
        }
        this.currentQuality = q;
        this.currentDisplayW = displayWidth;
        this.currentDisplayH = displayHeight;
        this.activeBackend = q == UpscaleQuality.NATIVE_AA ? UpscaleBackendType.DLSS_DLAA : UpscaleBackendType.DLSS_SR;
        this.optionsConfigured = false; // sent with the next frame, once its colour format is known
        this.failureLogged = false;
    }

    /** Fills {@code sl::DLSSOptions}. */
    static void populateOptions(MemorySegment opts, UpscaleQuality q, int displayWidth, int displayHeight, boolean hdr) {
        opts.fill((byte) 0);
        StreamlineAbiLayouts.writeBaseHeader(
                opts, StreamlineAbiLayouts.GUID_DLSS_OPTIONS,
                StreamlineAbiLayouts.K_STRUCT_VERSION_3, MemorySegment.NULL);
        opts.set(ValueLayout.JAVA_INT, 32L, q.slDlssMode());
        opts.set(ValueLayout.JAVA_INT, 36L, displayWidth);
        opts.set(ValueLayout.JAVA_INT, 40L, displayHeight);
        opts.set(ValueLayout.JAVA_FLOAT, 44L, 0.0f); // deprecated sharpness
        opts.set(ValueLayout.JAVA_FLOAT, 48L, 1.0f); // preExposure
        opts.set(ValueLayout.JAVA_FLOAT, 52L, 1.0f); // exposureScale
        opts.set(ValueLayout.JAVA_BYTE, 56L, bool(hdr)); // colorBuffersHDR
        opts.set(ValueLayout.JAVA_BYTE, 57L, StreamlineAbiLayouts.SL_FALSE); // indicatorInvertAxisX
        opts.set(ValueLayout.JAVA_BYTE, 58L, StreamlineAbiLayouts.SL_FALSE); // indicatorInvertAxisY
        // Transformer presets: K for DLAA/Quality/Balanced, M for Performance, L for Ultra Performance
        opts.set(ValueLayout.JAVA_INT, 60L, StreamlineAbiLayouts.DLSS_PRESET_K);
        opts.set(ValueLayout.JAVA_INT, 64L, StreamlineAbiLayouts.DLSS_PRESET_K);
        opts.set(ValueLayout.JAVA_INT, 68L, StreamlineAbiLayouts.DLSS_PRESET_K);
        opts.set(ValueLayout.JAVA_INT, 72L, StreamlineAbiLayouts.DLSS_PRESET_M);
        opts.set(ValueLayout.JAVA_INT, 76L, StreamlineAbiLayouts.DLSS_PRESET_L);
        opts.set(ValueLayout.JAVA_INT, 80L, StreamlineAbiLayouts.DLSS_PRESET_K);
        opts.set(ValueLayout.JAVA_BYTE, 84L, StreamlineAbiLayouts.SL_TRUE);  // useAutoExposure
        opts.set(ValueLayout.JAVA_BYTE, 85L, StreamlineAbiLayouts.SL_FALSE); // alphaUpscalingEnabled
    }

    private DispatchMetrics skip(String step, String reason) {
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("DLSS skipped a frame, {}: {} (further ones are not logged)", step, reason);
        }
        return DispatchMetrics.skipped(activeBackend);
    }

    private static byte bool(boolean value) {
        return value ? StreamlineAbiLayouts.SL_TRUE : StreamlineAbiLayouts.SL_FALSE;
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (bindings == null || currentDisplayW <= 0 || inputs == null || !inputs.hasRequiredTargets()) {
            return DispatchMetrics.skipped(activeBackend);
        }
        if (inputs.depthInput() == null || !inputs.depthInput().isPresent()
                || inputs.motionVectors() == null || !inputs.motionVectors().isPresent()) {
            return skip("missing input", "DLSS needs both depth and motion vectors");
        }
        long startNs = System.nanoTime();
        try (Arena frameArena = Arena.ofConfined()) {
            MemorySegment viewport = allocateViewport(frameArena, PRIMARY_VIEWPORT_ID);
            int rc;
            if (!optionsConfigured || optionsHdr != inputs.hdrInput()) {
                MemorySegment opts = frameArena.allocate(StreamlineAbiLayouts.SL_DLSS_OPTIONS);
                populateOptions(opts, currentQuality, currentDisplayW, currentDisplayH, inputs.hdrInput());
                rc = bindings.dlssSetOptions(viewport, opts);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return skip("slDLSSSetOptions", StreamlineAbiLayouts.resultName(rc));
                }
                optionsConfigured = true;
                optionsHdr = inputs.hdrInput();
            }

            MemorySegment frameIndexSeg = frameArena.allocate(ValueLayout.JAVA_INT);
            frameIndexSeg.set(ValueLayout.JAVA_INT, 0L, (int) inputs.frameIndex());
            MemorySegment frameTokenSlot = frameArena.allocate(ValueLayout.ADDRESS);
            rc = bindings.getNewFrameToken(frameTokenSlot, frameIndexSeg);
            if (rc != StreamlineAbiLayouts.RESULT_OK) {
                return skip("slGetNewFrameToken", StreamlineAbiLayouts.resultName(rc));
            }
            MemorySegment frameToken = frameTokenSlot.get(ValueLayout.ADDRESS, 0L);

            // 1. Set per-frame common constants
            MemorySegment constants = frameArena.allocate(StreamlineAbiLayouts.SL_CONSTANTS);
            populateConstants(constants, inputs);
            rc = bindings.setConstants(constants, frameToken, viewport);
            if (rc != StreamlineAbiLayouts.RESULT_OK) {
                return skip("slSetConstants", StreamlineAbiLayouts.resultName(rc));
            }

            // 2. Tag the frame's images
            List<MemorySegment> tags = new ArrayList<>(5);
            tags.add(buildTag(frameArena, inputs.colorInput(), StreamlineAbiLayouts.K_BUFFER_TYPE_SCALING_INPUT_COLOR));
            tags.add(buildTag(frameArena, inputs.outputColor(), StreamlineAbiLayouts.K_BUFFER_TYPE_SCALING_OUTPUT_COLOR));
            tags.add(buildTag(frameArena, inputs.depthInput(), StreamlineAbiLayouts.K_BUFFER_TYPE_DEPTH));
            tags.add(buildTag(frameArena, inputs.motionVectors(), StreamlineAbiLayouts.K_BUFFER_TYPE_MOTION_VECTORS));
            if (inputs.reactiveMask() != null && inputs.reactiveMask().isPresent()) {
                tags.add(buildTag(frameArena, inputs.reactiveMask(), StreamlineAbiLayouts.K_BUFFER_TYPE_BIAS_CURRENT_COLOR_HINT));
            }

            long tagSize = StreamlineAbiLayouts.SL_RESOURCE_TAG.byteSize();
            MemorySegment tagArray = frameArena.allocate(tagSize * tags.size(), 8L);
            for (int i = 0; i < tags.size(); i++) {
                MemorySegment.copy(tags.get(i), 0L, tagArray, i * tagSize, tagSize);
            }

            MemorySegment cmdBuf = MemorySegment.ofAddress(inputs.vkCommandBuffer());
            rc = bindings.setTagForFrame(frameToken, viewport, tagArray, tags.size(), cmdBuf);
            if (rc != StreamlineAbiLayouts.RESULT_OK) {
                return skip("slSetTagForFrame", StreamlineAbiLayouts.resultName(rc));
            }

            // 3. Evaluate DLSS feature
            MemorySegment inputsArray = frameArena.allocate(ValueLayout.ADDRESS, 1);
            inputsArray.set(ValueLayout.ADDRESS, 0L, viewport);
            rc = bindings.evaluateFeature(
                    StreamlineAbiLayouts.K_FEATURE_DLSS, frameToken, inputsArray, 1, cmdBuf);
            if (rc != StreamlineAbiLayouts.RESULT_OK) {
                return skip("slEvaluateFeature", StreamlineAbiLayouts.resultName(rc));
            }
            double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
            return new DispatchMetrics(true, elapsedMs, activeBackend);
        }
    }

    private static MemorySegment allocateViewport(Arena arena, int id) {
        MemorySegment vp = arena.allocate(StreamlineAbiLayouts.SL_VIEWPORT_HANDLE);
        vp.fill((byte) 0);
        StreamlineAbiLayouts.writeBaseHeader(
                vp, StreamlineAbiLayouts.GUID_VIEWPORT_HANDLE,
                StreamlineAbiLayouts.K_STRUCT_VERSION_1, MemorySegment.NULL);
        vp.set(ValueLayout.JAVA_INT, 32L, id);
        return vp;
    }

    private static MemorySegment buildTag(Arena arena, com.ashfall.upscale.pipeline.VulkanImageRef img, int bufferType) {
        MemorySegment res = arena.allocate(StreamlineAbiLayouts.SL_RESOURCE);
        StreamlineAbiLayouts.writeVulkanResource(res, img);
        MemorySegment tag = arena.allocate(StreamlineAbiLayouts.SL_RESOURCE_TAG);
        StreamlineAbiLayouts.writeResourceTag(
                tag, res, bufferType, StreamlineAbiLayouts.RESOURCE_LIFECYCLE_VALID_UNTIL_EVALUATE,
                img.width(), img.height());
        return tag;
    }

    static void populateConstants(MemorySegment seg, UpscaleFrameInputs inputs) {
        seg.fill((byte) 0);
        StreamlineAbiLayouts.writeBaseHeader(
                seg, StreamlineAbiLayouts.GUID_CONSTANTS,
                StreamlineAbiLayouts.K_STRUCT_VERSION_2, MemorySegment.NULL);
        float aspect = inputs.displayHeight() > 0 ? (float) inputs.displayWidth() / inputs.displayHeight() : 16.0f / 9.0f;
        Matrix4f viewToClip = inputs.reverseZ()
                ? new Matrix4f().setPerspective(inputs.cameraFovYRadians(), aspect, inputs.cameraFar(), inputs.cameraNear(), true)
                : new Matrix4f().setPerspective(inputs.cameraFovYRadians(), aspect, inputs.cameraNear(), inputs.cameraFar(), true);
        Matrix4f clipToPrevClip = new Matrix4f();
        if (inputs.prevViewProj() != null && inputs.currInvViewProj() != null) {
            clipToPrevClip.set(inputs.prevViewProj()).mul(new Matrix4f().set(inputs.currInvViewProj()));
        }
        StreamlineAbiLayouts.writeMatrix(seg, 32L, viewToClip.get(new float[16]));
        StreamlineAbiLayouts.writeMatrix(seg, 96L, viewToClip.invert(new Matrix4f()).get(new float[16]));
        StreamlineAbiLayouts.writeMatrix(seg, 160L, null); // clipToLensClip = identity
        StreamlineAbiLayouts.writeMatrix(seg, 224L, clipToPrevClip.get(new float[16]));
        StreamlineAbiLayouts.writeMatrix(seg, 288L, clipToPrevClip.invert(new Matrix4f()).get(new float[16]));

        seg.set(ValueLayout.JAVA_FLOAT, 352L, inputs.jitterOffsetX());
        seg.set(ValueLayout.JAVA_FLOAT, 356L, inputs.jitterOffsetY());
        // UpscaleFrameInputs scales vectors to render pixels (FSR's convention); Streamline wants fractions of the frame.
        seg.set(ValueLayout.JAVA_FLOAT, 360L, inputs.motionVectorScaleX() / Math.max(1, inputs.renderWidth()));
        seg.set(ValueLayout.JAVA_FLOAT, 364L, inputs.motionVectorScaleY() / Math.max(1, inputs.renderHeight()));
        seg.set(ValueLayout.JAVA_FLOAT, 368L, 0.0f);
        seg.set(ValueLayout.JAVA_FLOAT, 372L, 0.0f);

        writeVec3(seg, 376L, inputs.cameraPos(), 0.0f, 0.0f, 0.0f);
        writeVec3(seg, 388L, inputs.cameraUp(), 0.0f, 1.0f, 0.0f);
        writeVec3(seg, 400L, inputs.cameraRight(), 1.0f, 0.0f, 0.0f);
        writeVec3(seg, 412L, inputs.cameraFwd(), 0.0f, 0.0f, -1.0f);

        seg.set(ValueLayout.JAVA_FLOAT, 424L, inputs.cameraNear());
        seg.set(ValueLayout.JAVA_FLOAT, 428L, inputs.cameraFar());
        seg.set(ValueLayout.JAVA_FLOAT, 432L, inputs.cameraFovYRadians());
        seg.set(ValueLayout.JAVA_FLOAT, 436L, aspect);
        seg.set(ValueLayout.JAVA_FLOAT, 440L, StreamlineAbiLayouts.INVALID_FLOAT);

        seg.set(ValueLayout.JAVA_BYTE, 444L, bool(inputs.reverseZ()));
        seg.set(ValueLayout.JAVA_BYTE, 445L, StreamlineAbiLayouts.SL_TRUE);  // cameraMotionIncluded
        seg.set(ValueLayout.JAVA_BYTE, 446L, StreamlineAbiLayouts.SL_FALSE); // 2D motion vectors
        seg.set(ValueLayout.JAVA_BYTE, 447L, bool(inputs.cameraReset()));
        seg.set(ValueLayout.JAVA_BYTE, 448L, StreamlineAbiLayouts.SL_FALSE); // orthographicProjection
        seg.set(ValueLayout.JAVA_BYTE, 449L, StreamlineAbiLayouts.SL_FALSE); // motionVectorsDilated
        seg.set(ValueLayout.JAVA_BYTE, 450L, StreamlineAbiLayouts.SL_FALSE); // motionVectorsJittered
        seg.set(ValueLayout.JAVA_FLOAT, 452L, 40.0f);
    }

    private static void writeVec3(MemorySegment seg, long offset, float[] v, float dx, float dy, float dz) {
        if (v != null && v.length >= 3) {
            seg.set(ValueLayout.JAVA_FLOAT, offset, v[0]);
            seg.set(ValueLayout.JAVA_FLOAT, offset + 4L, v[1]);
            seg.set(ValueLayout.JAVA_FLOAT, offset + 8L, v[2]);
        } else {
            seg.set(ValueLayout.JAVA_FLOAT, offset, dx);
            seg.set(ValueLayout.JAVA_FLOAT, offset + 4L, dy);
            seg.set(ValueLayout.JAVA_FLOAT, offset + 8L, dz);
        }
    }

    /** The GPU must be idle. */
    @Override
    public void close() {
        if (optionsConfigured && bootstrap.ownsPresent()) {
            try (Arena arena = Arena.ofConfined()) {
                bindings.freeResources(StreamlineAbiLayouts.K_FEATURE_DLSS, allocateViewport(arena, PRIMARY_VIEWPORT_ID));
            } catch (Throwable t) {
                LOGGER.warn("Freeing DLSS failed", t);
            }
        }
        optionsConfigured = false;
        bindings = null;
    }
}
