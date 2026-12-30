package com.ashfall.upscale.pipeline;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.RecordComponent;
import java.util.Optional;

/**
 * Optional soft runtime bridge to {@code ashfall-lod}'s {@code com.ashfall.lod.api.LodDepthProvider}
 * contract (coordinated via {@code com.ashfall.lod.api.LodDepthProviderRegistry#get()}).
 *
 * <p>Binding dynamically via {@link MethodHandle} keeps {@code ashfall-upscale} 100% standalone
 * when {@code ashfall-lod} is absent, while seamlessly consuming fused Vanilla+LOD Reverse-Z depth,
 * LOD reactive mask, unjittered camera matrices, and timeline semaphore synchronization when both
 * mods are installed together.
 */
public final class LodDepthBridge {

    public static final String REGISTRY_CLASS = "com.ashfall.lod.api.LodDepthProviderRegistry";
    public static final String PROVIDER_CLASS = "com.ashfall.lod.api.LodDepthProvider";

    /**
     * Normalized view of {@code LodDepthProvider.DepthSnapshot} matching the cross-module contract.
     */
    public record LodDepthSnapshot(
            long fusedDepthVkImage,
            long fusedDepthVkImageView,
            int depthVkFormat,
            int depthVkImageLayout,
            long lodReactiveMaskVkImage,
            long lodReactiveMaskVkImageView,
            int width,
            int height,
            float nearPlane,
            float farPlane,
            boolean reverseZ,
            float[] currViewProj,
            float[] currInvViewProj,
            float[] prevViewProj,
            float jitterOffsetX,
            float jitterOffsetY,
            long renderCompleteTimelineSemaphore,
            long renderCompleteTimelineValue,
            long frameIndex
    ) {
        public boolean hasFusedDepth() {
            return fusedDepthVkImage != 0L && width > 0 && height > 0;
        }

        public boolean hasLodReactiveMask() {
            return lodReactiveMaskVkImage != 0L;
        }
    }

    /** Direct Java callback hook for tests or in-process adapters without reflection overhead. */
    public interface DirectHook {
        LodDepthSnapshot captureFrameDepth();
        void setCameraJitter(float jitterPixelsX, float jitterPixelsY, int renderWidth, int renderHeight);
        void setRenderTargetOverride(
                long colorVkImage, long colorVkImageView,
                long depthVkImage, long depthVkImageView,
                int width, int height
        );
    }

    private final String registryClassName;
    private final String providerClassName;
    private volatile DirectHook directHook;
    private volatile boolean discoveryAttempted = false;
    private MethodHandle registryGetHandle;
    private MethodHandle captureFrameDepthHandle;
    private MethodHandle setCameraJitterHandle;
    private MethodHandle setRenderTargetOverrideHandle;
    private SnapshotExtractor snapshotExtractor;

    public LodDepthBridge() {
        this(REGISTRY_CLASS, PROVIDER_CLASS);
    }

    /** Package-private constructor allowing unit tests to exercise reflective MethodHandle discovery. */
    LodDepthBridge(String registryClassName, String providerClassName) {
        this.registryClassName = registryClassName;
        this.providerClassName = providerClassName;
    }

    public void setDirectHook(DirectHook directHook) {
        this.directHook = directHook;
    }

    public boolean isAvailable() {
        if (directHook != null) {
            return true;
        }
        ensureDiscovered();
        return getProviderInstance() != null;
    }

    public Optional<LodDepthSnapshot> captureFrameDepth() {
        DirectHook hook = this.directHook;
        if (hook != null) {
            return Optional.ofNullable(hook.captureFrameDepth());
        }
        Object provider = getProviderInstance();
        if (provider == null || captureFrameDepthHandle == null) {
            return Optional.empty();
        }
        try {
            Object rawSnapshot = captureFrameDepthHandle.invoke(provider);
            if (rawSnapshot instanceof Optional<?> opt) {
                rawSnapshot = opt.orElse(null);
            }
            if (rawSnapshot == null) {
                return Optional.empty();
            }
            if (snapshotExtractor == null) {
                snapshotExtractor = SnapshotExtractor.forClass(rawSnapshot.getClass());
            }
            return Optional.of(snapshotExtractor.extract(rawSnapshot));
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    public void setCameraJitter(float jitterPixelsX, float jitterPixelsY, int renderWidth, int renderHeight) {
        DirectHook hook = this.directHook;
        if (hook != null) {
            hook.setCameraJitter(jitterPixelsX, jitterPixelsY, renderWidth, renderHeight);
            return;
        }
        Object provider = getProviderInstance();
        if (provider == null || setCameraJitterHandle == null) {
            return;
        }
        try {
            setCameraJitterHandle.invoke(provider, jitterPixelsX, jitterPixelsY, renderWidth, renderHeight);
        } catch (Throwable ignored) {
            // Optional integration — never crash host renderer
        }
    }

    public void setRenderTargetOverride(
            long colorVkImage, long colorVkImageView,
            long depthVkImage, long depthVkImageView,
            int width, int height
    ) {
        DirectHook hook = this.directHook;
        if (hook != null) {
            hook.setRenderTargetOverride(colorVkImage, colorVkImageView, depthVkImage, depthVkImageView, width, height);
            return;
        }
        Object provider = getProviderInstance();
        if (provider == null || setRenderTargetOverrideHandle == null) {
            return;
        }
        try {
            setRenderTargetOverrideHandle.invoke(
                    provider,
                    colorVkImage, colorVkImageView,
                    depthVkImage, depthVkImageView,
                    width, height
            );
        } catch (Throwable ignored) {
            // Optional integration
        }
    }

    /** Clears any active render-target override when upscaling is disabled. */
    public void clearRenderTargetOverride() {
        setRenderTargetOverride(0L, 0L, 0L, 0L, 0, 0);
    }

    private Object getProviderInstance() {
        ensureDiscovered();
        if (registryGetHandle == null) {
            return null;
        }
        try {
            Object raw = registryGetHandle.invoke();
            if (raw instanceof Optional<?> opt) {
                return opt.orElse(null);
            }
            return raw;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void ensureDiscovered() {
        if (discoveryAttempted) {
            return;
        }
        synchronized (this) {
            if (discoveryAttempted) {
                return;
            }
            discoveryAttempted = true;
            try {
                ClassLoader loader = LodDepthBridge.class.getClassLoader();
                Class<?> registryClass = Class.forName(registryClassName, false, loader);
                Class<?> providerClass = Class.forName(providerClassName, false, loader);
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();

                // Supports both Optional<LodDepthProvider> (ashfall-lod actual signature) and direct LodDepthProvider
                registryGetHandle = lookup.unreflect(registryClass.getMethod("get"));
                captureFrameDepthHandle = lookup.unreflect(providerClass.getMethod("captureFrameDepth"));
                setCameraJitterHandle = lookup.findVirtual(
                        providerClass,
                        "setCameraJitter",
                        MethodType.methodType(void.class, float.class, float.class, int.class, int.class)
                );
                setRenderTargetOverrideHandle = lookup.findVirtual(
                        providerClass,
                        "setRenderTargetOverride",
                        MethodType.methodType(void.class, long.class, long.class, long.class, long.class, int.class, int.class)
                );
            } catch (Throwable ignored) {
                registryGetHandle = null;
                captureFrameDepthHandle = null;
                setCameraJitterHandle = null;
                setRenderTargetOverrideHandle = null;
            }
        }
    }

    private static final class SnapshotExtractor {
        private final MethodHandle fusedDepthVkImage;
        private final MethodHandle fusedDepthVkImageView;
        private final MethodHandle depthVkFormat;
        private final MethodHandle depthVkImageLayout;
        private final MethodHandle lodReactiveMaskVkImage;
        private final MethodHandle lodReactiveMaskVkImageView;
        private final MethodHandle width;
        private final MethodHandle height;
        private final MethodHandle nearPlane;
        private final MethodHandle farPlane;
        private final MethodHandle reverseZ;
        private final MethodHandle currViewProj;
        private final MethodHandle currInvViewProj;
        private final MethodHandle prevViewProj;
        private final MethodHandle jitterOffsetX;
        private final MethodHandle jitterOffsetY;
        private final MethodHandle timelineSem;
        private final MethodHandle timelineVal;
        private final MethodHandle frameIndex;

        private SnapshotExtractor(Class<?> cls) throws Throwable {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            fusedDepthVkImage = findAccessor(lookup, cls, "fusedDepthVkImage", long.class);
            fusedDepthVkImageView = findAccessor(lookup, cls, "fusedDepthVkImageView", long.class);
            depthVkFormat = findAccessor(lookup, cls, "depthVkFormat", int.class);
            depthVkImageLayout = findAccessor(lookup, cls, "depthVkImageLayout", int.class);
            lodReactiveMaskVkImage = findAccessor(lookup, cls, "lodReactiveMaskVkImage", long.class);
            lodReactiveMaskVkImageView = findAccessor(lookup, cls, "lodReactiveMaskVkImageView", long.class);
            width = findAccessor(lookup, cls, "width", int.class);
            height = findAccessor(lookup, cls, "height", int.class);
            nearPlane = findAccessor(lookup, cls, "nearPlane", float.class);
            farPlane = findAccessor(lookup, cls, "farPlane", float.class);
            reverseZ = findAccessor(lookup, cls, "reverseZ", boolean.class);
            currViewProj = findAccessor(lookup, cls, "currViewProj", float[].class);
            currInvViewProj = findAccessor(lookup, cls, "currInvViewProj", float[].class);
            prevViewProj = findAccessor(lookup, cls, "prevViewProj", float[].class);
            jitterOffsetX = findAccessor(lookup, cls, "jitterOffsetX", float.class);
            jitterOffsetY = findAccessor(lookup, cls, "jitterOffsetY", float.class);
            timelineSem = findAccessor(lookup, cls, "renderCompleteTimelineSemaphore", long.class);
            timelineVal = findAccessor(lookup, cls, "renderCompleteTimelineValue", long.class);
            frameIndex = findAccessor(lookup, cls, "frameIndex", long.class);
        }

        private static MethodHandle findAccessor(MethodHandles.Lookup lookup, Class<?> cls, String name, Class<?> ret) throws Throwable {
            if (cls.isRecord()) {
                for (RecordComponent rc : cls.getRecordComponents()) {
                    if (rc.getName().equals(name)) {
                        return lookup.unreflect(rc.getAccessor());
                    }
                }
            }
            return lookup.findVirtual(cls, name, MethodType.methodType(ret));
        }

        static SnapshotExtractor forClass(Class<?> cls) throws Throwable {
            return new SnapshotExtractor(cls);
        }

        LodDepthSnapshot extract(Object raw) throws Throwable {
            return new LodDepthSnapshot(
                    (long) fusedDepthVkImage.invoke(raw),
                    (long) fusedDepthVkImageView.invoke(raw),
                    (int) depthVkFormat.invoke(raw),
                    (int) depthVkImageLayout.invoke(raw),
                    (long) lodReactiveMaskVkImage.invoke(raw),
                    (long) lodReactiveMaskVkImageView.invoke(raw),
                    (int) width.invoke(raw),
                    (int) height.invoke(raw),
                    (float) nearPlane.invoke(raw),
                    (float) farPlane.invoke(raw),
                    (boolean) reverseZ.invoke(raw),
                    (float[]) currViewProj.invoke(raw),
                    (float[]) currInvViewProj.invoke(raw),
                    (float[]) prevViewProj.invoke(raw),
                    (float) jitterOffsetX.invoke(raw),
                    (float) jitterOffsetY.invoke(raw),
                    (long) timelineSem.invoke(raw),
                    (long) timelineVal.invoke(raw),
                    (long) frameIndex.invoke(raw)
            );
        }
    }
}
