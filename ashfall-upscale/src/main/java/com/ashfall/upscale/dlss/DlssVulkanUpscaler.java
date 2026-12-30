package com.ashfall.upscale.dlss;

import com.ashfall.upscale.pipeline.IVulkanUpscaler;
import com.ashfall.upscale.pipeline.UpscaleBackendType;
import com.ashfall.upscale.pipeline.UpscaleFrameInputs;
import com.ashfall.upscale.pipeline.UpscaleQuality;
import com.ashfall.upscale.pipeline.VulkanDeviceHandles;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Phase B NVIDIA Streamline Vulkan upscaler (DLSS Super Resolution & DLAA) via pure Java 25 FFM.
 *
 * <p>Operates strictly on NVIDIA RTX GPUs ({@code vendorId == 0x10DE}) with Manual Vulkan Hooking
 * ({@code slSetVulkanInfo}, {@code slSetTagForFrame}, {@code slEvaluateFeature}) and cleanly
 * hides itself on AMD/Intel/MoltenVK hardware.
 */
public final class DlssVulkanUpscaler implements IVulkanUpscaler {

    private static final int PRIMARY_VIEWPORT_ID = 0;

    private final List<Path> nativeSearchDirs;
    private final StreamlineVulkanBootstrap bootstrap;
    private StreamlineNativeBindings bindings;
    private VulkanDeviceHandles deviceHandles;

    private boolean vulkanInfoRegistered = false;
    private boolean optionsConfigured = false;
    private UpscaleQuality currentQuality = UpscaleQuality.QUALITY;
    private int currentDisplayW;
    private int currentDisplayH;
    private UpscaleBackendType activeBackend = UpscaleBackendType.DLSS_SR;

    public DlssVulkanUpscaler(List<Path> nativeSearchDirs) {
        this(nativeSearchDirs, StreamlineVulkanBootstrap.get());
    }

    public DlssVulkanUpscaler(List<Path> nativeSearchDirs, StreamlineVulkanBootstrap bootstrap) {
        this.nativeSearchDirs = nativeSearchDirs == null ? List.of() : List.copyOf(nativeSearchDirs);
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
        if (!bootstrap.isDlssRequirementsReady()) {
            bootstrap.initializeEarly(nativeSearchDirs);
        }
        this.bindings = bootstrap.bindings();
        if (this.bindings == null || !bootstrap.isDlssRequirementsReady()) {
            return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR,
                    "sl.interposer native library or DLSS plugin unavailable");
        }
        this.deviceHandles = handles;

        try (Arena arena = Arena.ofConfined()) {
            // 1. Register manual Vulkan handles via slSetVulkanInfo
            if (!vulkanInfoRegistered) {
                MemorySegment vkInfo = arena.allocate(StreamlineAbiLayouts.SL_VULKAN_INFO);
                vkInfo.fill((byte) 0);
                StreamlineAbiLayouts.writeBaseHeader(
                        vkInfo, StreamlineAbiLayouts.GUID_VULKAN_INFO,
                        StreamlineAbiLayouts.K_STRUCT_VERSION_3, MemorySegment.NULL);
                StreamlineAbiLayouts.VK_INFO_DEVICE.set(vkInfo, 0L, MemorySegment.ofAddress(handles.vkDevice()));
                StreamlineAbiLayouts.VK_INFO_INSTANCE.set(vkInfo, 0L, MemorySegment.ofAddress(handles.vkInstance()));
                StreamlineAbiLayouts.VK_INFO_PHYS_DEVICE.set(vkInfo, 0L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));
                vkInfo.set(ValueLayout.JAVA_INT, 56L, handles.effectiveComputeQueueIndex());
                vkInfo.set(ValueLayout.JAVA_INT, 60L, handles.effectiveComputeQueueFamily());
                vkInfo.set(ValueLayout.JAVA_INT, 64L, handles.graphicsQueueIndex());
                vkInfo.set(ValueLayout.JAVA_INT, 68L, handles.graphicsQueueFamily());
                int rc = bindings.setVulkanInfo(vkInfo);
                if (rc != StreamlineAbiLayouts.RESULT_OK) {
                    return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR,
                            "slSetVulkanInfo failed (rc=" + rc + ")");
                }
                vulkanInfoRegistered = true;
            }

            // 2. Verify DLSS support on this physical device via slIsFeatureSupported
            MemorySegment adapter = arena.allocate(StreamlineAbiLayouts.SL_ADAPTER_INFO);
            adapter.fill((byte) 0);
            StreamlineAbiLayouts.writeBaseHeader(
                    adapter, StreamlineAbiLayouts.GUID_ADAPTER_INFO,
                    StreamlineAbiLayouts.K_STRUCT_VERSION_1, MemorySegment.NULL);
            adapter.set(ValueLayout.ADDRESS, 48L, MemorySegment.ofAddress(handles.vkPhysicalDevice()));

            int supportedRc = bindings.isFeatureSupported(StreamlineAbiLayouts.K_FEATURE_DLSS, adapter);
            if (supportedRc != StreamlineAbiLayouts.RESULT_OK) {
                return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR,
                        "DLSS not supported on adapter (rc=" + supportedRc + ")");
            }
            return ProbeResult.supported(UpscaleBackendType.DLSS_SR, "SL 2.14 / DLSS",
                    "NVIDIA Streamline Manual Vulkan Hooking active");
        } catch (Throwable t) {
            return ProbeResult.unsupported(UpscaleBackendType.DLSS_SR, "Streamline probe error: " + t.getMessage());
        }
    }

    @Override
    public void resize(int renderWidth, int renderHeight, int displayWidth, int displayHeight, UpscaleQuality quality) {
        if (bindings == null || !vulkanInfoRegistered) {
            return;
        }
        UpscaleQuality q = quality == null ? UpscaleQuality.QUALITY : quality;
        if (optionsConfigured && displayWidth == currentDisplayW && displayHeight == currentDisplayH && q == currentQuality) {
            return;
        }
        this.currentQuality = q;
        this.currentDisplayW = displayWidth;
        this.currentDisplayH = displayHeight;
        this.activeBackend = (q == UpscaleQuality.NATIVE_AA)
                ? UpscaleBackendType.DLSS_DLAA
                : UpscaleBackendType.DLSS_SR;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment viewport = allocateViewport(arena, PRIMARY_VIEWPORT_ID);
            MemorySegment opts = arena.allocate(StreamlineAbiLayouts.SL_DLSS_OPTIONS);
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
            opts.set(ValueLayout.JAVA_BYTE, 56L, StreamlineAbiLayouts.SL_TRUE);  // colorBuffersHDR
            opts.set(ValueLayout.JAVA_BYTE, 57L, StreamlineAbiLayouts.SL_FALSE); // indicatorInvertAxisX
            opts.set(ValueLayout.JAVA_BYTE, 58L, StreamlineAbiLayouts.SL_FALSE); // indicatorInvertAxisY
            // Modern Transformer presets (K for DLAA/Quality/Balanced, M for Perf, L for UltraPerf)
            opts.set(ValueLayout.JAVA_INT, 60L, StreamlineAbiLayouts.DLSS_PRESET_K);
            opts.set(ValueLayout.JAVA_INT, 64L, StreamlineAbiLayouts.DLSS_PRESET_K);
            opts.set(ValueLayout.JAVA_INT, 68L, StreamlineAbiLayouts.DLSS_PRESET_K);
            opts.set(ValueLayout.JAVA_INT, 72L, StreamlineAbiLayouts.DLSS_PRESET_M);
            opts.set(ValueLayout.JAVA_INT, 76L, StreamlineAbiLayouts.DLSS_PRESET_L);
            opts.set(ValueLayout.JAVA_INT, 80L, StreamlineAbiLayouts.DLSS_PRESET_K);
            opts.set(ValueLayout.JAVA_BYTE, 84L, StreamlineAbiLayouts.SL_TRUE);  // useAutoExposure
            opts.set(ValueLayout.JAVA_BYTE, 85L, StreamlineAbiLayouts.SL_FALSE); // alphaUpscalingEnabled

            int rc = bindings.dlssSetOptions(viewport, opts);
            this.optionsConfigured = (rc == StreamlineAbiLayouts.RESULT_OK);
        }
    }

    @Override
    public DispatchMetrics dispatch(UpscaleFrameInputs inputs) {
        if (!optionsConfigured || bindings == null || inputs == null || !inputs.hasRequiredTargets()) {
            return DispatchMetrics.skipped(activeBackend);
        }
        long startNs = System.nanoTime();
        try (Arena frameArena = Arena.ofConfined()) {
            MemorySegment frameIndexSeg = frameArena.allocate(ValueLayout.JAVA_INT);
            frameIndexSeg.set(ValueLayout.JAVA_INT, 0L, (int) inputs.frameIndex());
            MemorySegment frameTokenSlot = frameArena.allocate(ValueLayout.ADDRESS);
            if (bindings.getNewFrameToken(frameTokenSlot, frameIndexSeg) != StreamlineAbiLayouts.RESULT_OK) {
                return DispatchMetrics.skipped(activeBackend);
            }
            MemorySegment frameToken = frameTokenSlot.get(ValueLayout.ADDRESS, 0L);
            MemorySegment viewport = allocateViewport(frameArena, PRIMARY_VIEWPORT_ID);

            // 1. Set per-frame common constants
            MemorySegment constants = frameArena.allocate(StreamlineAbiLayouts.SL_CONSTANTS);
            populateConstants(constants, inputs);
            if (bindings.setConstants(constants, frameToken, viewport) != StreamlineAbiLayouts.RESULT_OK) {
                return DispatchMetrics.skipped(activeBackend);
            }

            // 2. Tag frame resources (color in, output, depth, motion vectors, optional reactive mask)
            List<MemorySegment> tags = new ArrayList<>(5);
            tags.add(buildTag(frameArena, inputs.colorInput(), StreamlineAbiLayouts.K_BUFFER_TYPE_SCALING_INPUT_COLOR));
            tags.add(buildTag(frameArena, inputs.outputColor(), StreamlineAbiLayouts.K_BUFFER_TYPE_SCALING_OUTPUT_COLOR));
            if (inputs.depthInput() != null && inputs.depthInput().isPresent()) {
                tags.add(buildTag(frameArena, inputs.depthInput(), StreamlineAbiLayouts.K_BUFFER_TYPE_DEPTH));
            }
            if (inputs.motionVectors() != null && inputs.motionVectors().isPresent()) {
                tags.add(buildTag(frameArena, inputs.motionVectors(), StreamlineAbiLayouts.K_BUFFER_TYPE_MOTION_VECTORS));
            }
            if (inputs.reactiveMask() != null && inputs.reactiveMask().isPresent()) {
                tags.add(buildTag(frameArena, inputs.reactiveMask(), StreamlineAbiLayouts.K_BUFFER_TYPE_REACTIVE_MASK_HINT));
            }

            long tagSize = StreamlineAbiLayouts.SL_RESOURCE_TAG.byteSize();
            MemorySegment tagArray = frameArena.allocate(tagSize * tags.size(), 8L);
            for (int i = 0; i < tags.size(); i++) {
                MemorySegment.copy(tags.get(i), 0L, tagArray, i * tagSize, tagSize);
            }

            MemorySegment cmdBuf = MemorySegment.ofAddress(inputs.vkCommandBuffer());
            if (bindings.setTagForFrame(frameToken, viewport, tagArray, tags.size(), cmdBuf) != StreamlineAbiLayouts.RESULT_OK) {
                return DispatchMetrics.skipped(activeBackend);
            }

            // 3. Evaluate DLSS feature
            MemorySegment inputsArray = frameArena.allocate(ValueLayout.ADDRESS, 1);
            inputsArray.set(ValueLayout.ADDRESS, 0L, viewport);
            int evalRc = bindings.evaluateFeature(
                    StreamlineAbiLayouts.K_FEATURE_DLSS, frameToken, inputsArray, 1, cmdBuf);
            double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
            return new DispatchMetrics(evalRc == StreamlineAbiLayouts.RESULT_OK, elapsedMs, activeBackend);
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

    private static void populateConstants(MemorySegment seg, UpscaleFrameInputs inputs) {
        seg.fill((byte) 0);
        StreamlineAbiLayouts.writeBaseHeader(
                seg, StreamlineAbiLayouts.GUID_CONSTANTS,
                StreamlineAbiLayouts.K_STRUCT_VERSION_2, MemorySegment.NULL);
        StreamlineAbiLayouts.writeRowMajorFromColMajor(seg, 32L, inputs.currViewProj());
        StreamlineAbiLayouts.writeRowMajorFromColMajor(seg, 96L, inputs.currInvViewProj());
        StreamlineAbiLayouts.writeRowMajorFromColMajor(seg, 160L, null); // clipToLensClip = identity
        StreamlineAbiLayouts.writeRowMajorFromColMajor(seg, 224L, inputs.prevViewProj());
        StreamlineAbiLayouts.writeRowMajorFromColMajor(seg, 288L, null);

        seg.set(ValueLayout.JAVA_FLOAT, 352L, inputs.jitterOffsetX());
        seg.set(ValueLayout.JAVA_FLOAT, 356L, inputs.jitterOffsetY());
        seg.set(ValueLayout.JAVA_FLOAT, 360L, inputs.motionVectorScaleX());
        seg.set(ValueLayout.JAVA_FLOAT, 364L, inputs.motionVectorScaleY());
        seg.set(ValueLayout.JAVA_FLOAT, 368L, 0.0f);
        seg.set(ValueLayout.JAVA_FLOAT, 372L, 0.0f);

        writeVec3(seg, 376L, inputs.cameraPos(), 0.0f, 0.0f, 0.0f);
        writeVec3(seg, 388L, inputs.cameraUp(), 0.0f, 1.0f, 0.0f);
        writeVec3(seg, 400L, inputs.cameraRight(), 1.0f, 0.0f, 0.0f);
        writeVec3(seg, 412L, inputs.cameraFwd(), 0.0f, 0.0f, -1.0f);

        seg.set(ValueLayout.JAVA_FLOAT, 424L, inputs.cameraNear());
        seg.set(ValueLayout.JAVA_FLOAT, 428L, inputs.cameraFar());
        seg.set(ValueLayout.JAVA_FLOAT, 432L, inputs.cameraFovYRadians());
        float aspect = inputs.displayHeight() > 0 ? (float) inputs.displayWidth() / (float) inputs.displayHeight() : 16.0f / 9.0f;
        seg.set(ValueLayout.JAVA_FLOAT, 436L, aspect);
        seg.set(ValueLayout.JAVA_FLOAT, 440L, StreamlineAbiLayouts.INVALID_FLOAT);

        seg.set(ValueLayout.JAVA_BYTE, 444L, inputs.reverseZ() ? StreamlineAbiLayouts.SL_TRUE : StreamlineAbiLayouts.SL_FALSE);
        seg.set(ValueLayout.JAVA_BYTE, 445L, StreamlineAbiLayouts.SL_TRUE);  // cameraMotionIncluded
        seg.set(ValueLayout.JAVA_BYTE, 446L, StreamlineAbiLayouts.SL_FALSE); // 2D motion vectors
        seg.set(ValueLayout.JAVA_BYTE, 447L, inputs.cameraReset() ? StreamlineAbiLayouts.SL_TRUE : StreamlineAbiLayouts.SL_FALSE);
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

    @Override
    public void close() {
        if (bindings != null && optionsConfigured) {
            try (Arena arena = Arena.ofConfined()) {
                bindings.freeResources(StreamlineAbiLayouts.K_FEATURE_DLSS, allocateViewport(arena, PRIMARY_VIEWPORT_ID));
            } catch (Throwable ignored) {
            }
        }
        optionsConfigured = false;
    }
}
