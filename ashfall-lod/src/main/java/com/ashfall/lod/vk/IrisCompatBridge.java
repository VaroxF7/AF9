package com.ashfall.lod.vk;

import java.util.Arrays;

/**
 * Clean-room Iris 1.12.5+ Vulkan G-buffer and Distant-Horizons-compatible uniform bridge.
 *
 * <p>When an Iris Vulkan shader pack is active, exposes extended LOD projection matrices and
 * clip planes ({@code dhProjection}, {@code dhProjectionInverse}, {@code dhNearPlane},
 * {@code dhFarPlane}) and redirects LOD outputs to Iris's Vulkan G-buffer targets so shader packs
 * apply unified shadows, water reflections, and atmospheric scattering to Ashfall LODs.
 */
public final class IrisCompatBridge {

    public static final String IRIS_API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";

    private final boolean irisDetected;
    private volatile boolean shaderPackActive;
    private volatile long gbufferAlbedoImageView;
    private volatile long gbufferNormalImageView;
    private volatile long gbufferLightmapImageView;
    private volatile long gbufferDepthImageView;

    public IrisCompatBridge() {
        this(detectIrisPresent());
    }

    public IrisCompatBridge(boolean irisDetected) {
        this.irisDetected = irisDetected;
    }

    private static boolean detectIrisPresent() {
        try {
            Class.forName(IRIS_API_CLASS, false, IrisCompatBridge.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    public boolean isIrisDetected() {
        return irisDetected;
    }

    public boolean isShaderPackActive() {
        return irisDetected && shaderPackActive;
    }

    public void updateIrisState(
            boolean active,
            long albedoView,
            long normalView,
            long lightmapView,
            long depthView
    ) {
        this.shaderPackActive = active;
        this.gbufferAlbedoImageView = albedoView;
        this.gbufferNormalImageView = normalView;
        this.gbufferLightmapImageView = lightmapView;
        this.gbufferDepthImageView = depthView;
    }

    public long gbufferAlbedoImageView() { return gbufferAlbedoImageView; }
    public long gbufferNormalImageView() { return gbufferNormalImageView; }
    public long gbufferLightmapImageView() { return gbufferLightmapImageView; }
    public long gbufferDepthImageView() { return gbufferDepthImageView; }

    /**
     * Produces Iris/DH-compatible uniform block values for the current frame.
     */
    public DhUniformSnapshot buildUniforms(
            float[] lodProjection16,
            float[] lodProjectionInv16,
            float nearPlane,
            float farPlane
    ) {
        return new DhUniformSnapshot(
                Arrays.copyOf(lodProjection16, 16),
                Arrays.copyOf(lodProjectionInv16, 16),
                nearPlane,
                farPlane
        );
    }

    public record DhUniformSnapshot(
            float[] dhProjection,
            float[] dhProjectionInverse,
            float dhNearPlane,
            float dhFarPlane
    ) {}
}
